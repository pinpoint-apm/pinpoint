/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.profiler.instrument.classloading;

import com.navercorp.pinpoint.bootstrap.instrument.aspect.Aspect;
import com.navercorp.pinpoint.common.util.IOUtils;
import com.navercorp.pinpoint.profiler.instrument.ASMVersion;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.signature.SignatureReader;
import org.objectweb.asm.signature.SignatureVisitor;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Finds the classes of a plugin jar that the target class loader must see by name.
 * <ul>
 * <li>The interfaces that InstrumentClass.addField(), addGetter() and addSetter() accept. The target class implements them.</li>
 * <li>The classes referenced by an @Aspect class. The body of the advice is copied into the target class.</li>
 * <li>The classes of the plugin jar referenced by the classes above.</li>
 * </ul>
 * The other classes can be loaded by a class loader whose parent is the target class loader.
 *
 * @author jaehong.kim
 */
public class ExposedClassResolver {

    private static final String CLASS_EXTENSION = ".class";
    private static final String MODULE_INFO = "module-info";
    private static final String ASPECT_DESCRIPTOR = Type.getDescriptor(Aspect.class);
    private static final String CLASS_INITIALIZER = "<clinit>";

    private final Logger logger = LogManager.getLogger(this.getClass());

    public PluginClassIndex resolve(JarFile jarFile) {
        Objects.requireNonNull(jarFile, "jarFile");

        final Set<String> classNames = readClassNames(jarFile);
        try {
            final Map<String, ClassNode> classNodeMap = readClassNodes(jarFile);
            final Set<String> exposedClassNames = resolveExposedClassNames(classNodeMap);
            final Set<String> closureClassNames = new HashSet<>();
            for (String exposedClassName : exposedClassNames) {
                final ClassNode classNode = classNodeMap.get(exposedClassName.replace('.', '/'));
                if (!isAccessorShape(classNode)) {
                    closureClassNames.add(exposedClassName);
                }
            }
            final Map<String, Set<String>> adviceReferenceMap = resolveAdviceReferences(classNodeMap, exposedClassNames);
            return new PluginClassIndex(classNames, exposedClassNames, closureClassNames, adviceReferenceMap);
        } catch (Exception e) {
            // The classes are defined into the target class loader, if the plugin jar cannot be analyzed.
            logger.warn("Failed to resolve the exposed classes. Expose all classes of the plugin jar. jarFile:{} Caused by:{}", jarFile.getName(), e.getMessage(), e);
            return PluginClassIndex.exposeAll(classNames);
        }
    }

    private Set<String> readClassNames(JarFile jarFile) {
        final Set<String> classNames = new HashSet<>();
        final Enumeration<JarEntry> entries = jarFile.entries();
        while (entries.hasMoreElements()) {
            final JarEntry jarEntry = entries.nextElement();
            final String className = toClassName(jarEntry.getName());
            if (className != null) {
                classNames.add(className);
            }
        }
        return classNames;
    }

    private String toClassName(String entryName) {
        if (!entryName.endsWith(CLASS_EXTENSION)) {
            return null;
        }
        final String internalName = entryName.substring(0, entryName.length() - CLASS_EXTENSION.length());
        if (internalName.equals(MODULE_INFO) || internalName.endsWith("/" + MODULE_INFO)) {
            return null;
        }
        return internalName.replace('/', '.');
    }

    private Map<String, ClassNode> readClassNodes(JarFile jarFile) throws IOException {
        final Map<String, ClassNode> classNodeMap = new HashMap<>();
        final Enumeration<JarEntry> entries = jarFile.entries();
        while (entries.hasMoreElements()) {
            final JarEntry jarEntry = entries.nextElement();
            if (toClassName(jarEntry.getName()) == null) {
                continue;
            }
            final byte[] classBinary = read(jarFile, jarEntry);
            final ClassNode classNode = new ClassNode();
            final ClassReader classReader = new ClassReader(classBinary);
            classReader.accept(classNode, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            classNodeMap.put(classNode.name, classNode);
        }
        return classNodeMap;
    }

    private byte[] read(JarFile jarFile, JarEntry jarEntry) throws IOException {
        final InputStream inputStream = jarFile.getInputStream(jarEntry);
        try {
            return IOUtils.toByteArray(inputStream);
        } finally {
            IOUtils.closeQuietly(inputStream);
        }
    }

    // key and value : internal name
    private Set<String> resolveExposedClassNames(Map<String, ClassNode> classNodeMap) {
        final Deque<String> queue = new ArrayDeque<>();
        for (ClassNode classNode : classNodeMap.values()) {
            if (isAccessorShape(classNode)) {
                queue.add(classNode.name);
            }
            if (isAspect(classNode)) {
                // The advice class is not loaded. It is read as a resource.
                for (String reference : getReferences(classNode)) {
                    if (!reference.equals(classNode.name)) {
                        queue.add(reference);
                    }
                }
            }
        }

        final Set<String> exposed = new HashSet<>();
        while (!queue.isEmpty()) {
            final String internalName = queue.poll();
            final ClassNode classNode = classNodeMap.get(internalName);
            if (classNode == null) {
                // not in the plugin jar
                continue;
            }
            if (isAspect(classNode)) {
                continue;
            }
            if (!exposed.add(internalName)) {
                continue;
            }
            queue.addAll(getReferences(classNode));
        }

        final Set<String> exposedClassNames = new HashSet<>();
        for (String internalName : exposed) {
            exposedClassNames.add(internalName.replace('/', '.'));
        }
        return exposedClassNames;
    }

    // key : advice class name, value : the exposed classes that the advice refers to directly
    private Map<String, Set<String>> resolveAdviceReferences(Map<String, ClassNode> classNodeMap, Set<String> exposedClassNames) {
        final Map<String, Set<String>> adviceReferenceMap = new HashMap<>();
        for (ClassNode classNode : classNodeMap.values()) {
            if (!isAspect(classNode)) {
                continue;
            }
            final Set<String> references = new HashSet<>();
            for (String reference : getReferences(classNode)) {
                final String className = reference.replace('/', '.');
                if (exposedClassNames.contains(className)) {
                    references.add(className);
                }
            }
            adviceReferenceMap.put(classNode.name.replace('/', '.'), references);
        }
        return adviceReferenceMap;
    }

    /**
     * The same condition as AccessorAnalyzer, GetterAnalyzer and SetterAnalyzer.
     */
    boolean isAccessorShape(ClassNode classNode) {
        if ((classNode.access & Opcodes.ACC_INTERFACE) == 0) {
            return false;
        }
        if ((classNode.access & Opcodes.ACC_ANNOTATION) != 0) {
            return false;
        }
        MethodNode getter = null;
        MethodNode setter = null;
        int methodCount = 0;
        for (MethodNode methodNode : classNode.methods) {
            if (CLASS_INITIALIZER.equals(methodNode.name)) {
                continue;
            }
            methodCount++;
            final Type[] argumentTypes = Type.getArgumentTypes(methodNode.desc);
            final Type returnType = Type.getReturnType(methodNode.desc);
            if (argumentTypes.length == 0 && returnType != Type.VOID_TYPE) {
                getter = methodNode;
            } else if (argumentTypes.length == 1 && returnType == Type.VOID_TYPE) {
                setter = methodNode;
            }
        }
        if (methodCount == 1) {
            return getter != null || setter != null;
        }
        if (methodCount == 2) {
            if (getter == null || setter == null) {
                return false;
            }
            final Type fieldType = Type.getReturnType(getter.desc);
            return fieldType.equals(Type.getArgumentTypes(setter.desc)[0]);
        }
        return false;
    }

    private boolean isAspect(ClassNode classNode) {
        return hasAnnotation(classNode.visibleAnnotations) || hasAnnotation(classNode.invisibleAnnotations);
    }

    private boolean hasAnnotation(List<AnnotationNode> annotations) {
        if (annotations == null) {
            return false;
        }
        for (AnnotationNode annotationNode : annotations) {
            if (ASPECT_DESCRIPTOR.equals(annotationNode.desc)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> getReferences(ClassNode classNode) {
        final Set<String> references = new HashSet<>();
        addInternalName(references, classNode.superName);
        for (String interfaceName : classNode.interfaces) {
            addInternalName(references, interfaceName);
        }
        // The generic signature and the type annotation are read by reflection. e.g. Method.getGenericReturnType()
        addSignature(references, classNode.signature);
        addAnnotations(references, classNode.visibleAnnotations);
        addAnnotations(references, classNode.invisibleAnnotations);
        addAnnotations(references, classNode.visibleTypeAnnotations);
        addAnnotations(references, classNode.invisibleTypeAnnotations);
        for (FieldNode fieldNode : classNode.fields) {
            addType(references, Type.getType(fieldNode.desc));
            addSignature(references, fieldNode.signature);
            addAnnotations(references, fieldNode.visibleAnnotations);
            addAnnotations(references, fieldNode.invisibleAnnotations);
            addAnnotations(references, fieldNode.visibleTypeAnnotations);
            addAnnotations(references, fieldNode.invisibleTypeAnnotations);
        }
        for (MethodNode methodNode : classNode.methods) {
            addMethodDescriptor(references, methodNode.desc);
            addSignature(references, methodNode.signature);
            addAnnotations(references, methodNode.visibleTypeAnnotations);
            addAnnotations(references, methodNode.invisibleTypeAnnotations);
            if (methodNode.exceptions != null) {
                for (String exception : methodNode.exceptions) {
                    addInternalName(references, exception);
                }
            }
            addAnnotations(references, methodNode.visibleAnnotations);
            addAnnotations(references, methodNode.invisibleAnnotations);
            addParameterAnnotations(references, methodNode.visibleParameterAnnotations);
            addParameterAnnotations(references, methodNode.invisibleParameterAnnotations);
            addAnnotationValue(references, methodNode.annotationDefault);
            if (methodNode.tryCatchBlocks != null) {
                for (TryCatchBlockNode tryCatchBlockNode : methodNode.tryCatchBlocks) {
                    // null : finally
                    addInternalName(references, tryCatchBlockNode.type);
                }
            }
            for (AbstractInsnNode insnNode : methodNode.instructions) {
                addInstruction(references, insnNode);
            }
        }
        return references;
    }

    private void addParameterAnnotations(Set<String> references, List<AnnotationNode>[] parameterAnnotations) {
        if (parameterAnnotations == null) {
            return;
        }
        for (List<AnnotationNode> annotations : parameterAnnotations) {
            addAnnotations(references, annotations);
        }
    }

    private void addSignature(Set<String> references, String signature) {
        if (signature == null) {
            return;
        }
        new SignatureReader(signature).accept(new SignatureCollector(references));
    }

    private void addAnnotations(Set<String> references, List<? extends AnnotationNode> annotations) {
        if (annotations == null) {
            return;
        }
        for (AnnotationNode annotationNode : annotations) {
            addAnnotationValue(references, annotationNode);
        }
    }

    // AnnotationNode.values : class(Type), enum(String[]{descriptor, name}), annotation(AnnotationNode), array(List)
    private void addAnnotationValue(Set<String> references, Object value) {
        if (value instanceof Type) {
            addType(references, (Type) value);
        } else if (value instanceof String[]) {
            addType(references, Type.getType(((String[]) value)[0]));
        } else if (value instanceof AnnotationNode) {
            final AnnotationNode annotationNode = (AnnotationNode) value;
            addType(references, Type.getType(annotationNode.desc));
            if (annotationNode.values != null) {
                // name and value pairs
                for (int i = 1; i < annotationNode.values.size(); i += 2) {
                    addAnnotationValue(references, annotationNode.values.get(i));
                }
            }
        } else if (value instanceof List) {
            for (Object element : (List<?>) value) {
                addAnnotationValue(references, element);
            }
        }
    }

    private void addInstruction(Set<String> references, AbstractInsnNode insnNode) {
        if (insnNode instanceof MethodInsnNode) {
            final MethodInsnNode methodInsnNode = (MethodInsnNode) insnNode;
            addInternalName(references, methodInsnNode.owner);
            addMethodDescriptor(references, methodInsnNode.desc);
        } else if (insnNode instanceof FieldInsnNode) {
            final FieldInsnNode fieldInsnNode = (FieldInsnNode) insnNode;
            addInternalName(references, fieldInsnNode.owner);
            addType(references, Type.getType(fieldInsnNode.desc));
        } else if (insnNode instanceof TypeInsnNode) {
            addInternalName(references, ((TypeInsnNode) insnNode).desc);
        } else if (insnNode instanceof MultiANewArrayInsnNode) {
            addType(references, Type.getType(((MultiANewArrayInsnNode) insnNode).desc));
        } else if (insnNode instanceof LdcInsnNode) {
            addConstant(references, ((LdcInsnNode) insnNode).cst);
        } else if (insnNode instanceof InvokeDynamicInsnNode) {
            final InvokeDynamicInsnNode invokeDynamicInsnNode = (InvokeDynamicInsnNode) insnNode;
            addMethodDescriptor(references, invokeDynamicInsnNode.desc);
            addConstant(references, invokeDynamicInsnNode.bsm);
            if (invokeDynamicInsnNode.bsmArgs != null) {
                for (Object bsmArg : invokeDynamicInsnNode.bsmArgs) {
                    addConstant(references, bsmArg);
                }
            }
        }
    }

    private void addConstant(Set<String> references, Object constant) {
        if (constant instanceof Type) {
            final Type type = (Type) constant;
            if (type.getSort() == Type.METHOD) {
                addMethodDescriptor(references, type.getDescriptor());
            } else {
                addType(references, type);
            }
        } else if (constant instanceof Handle) {
            final Handle handle = (Handle) constant;
            addInternalName(references, handle.getOwner());
            final String descriptor = handle.getDesc();
            if (descriptor.startsWith("(")) {
                addMethodDescriptor(references, descriptor);
            } else {
                addType(references, Type.getType(descriptor));
            }
        } else if (constant instanceof ConstantDynamic) {
            final ConstantDynamic constantDynamic = (ConstantDynamic) constant;
            addType(references, Type.getType(constantDynamic.getDescriptor()));
            addConstant(references, constantDynamic.getBootstrapMethod());
            for (int i = 0; i < constantDynamic.getBootstrapMethodArgumentCount(); i++) {
                addConstant(references, constantDynamic.getBootstrapMethodArgument(i));
            }
        }
    }

    private void addMethodDescriptor(Set<String> references, String methodDescriptor) {
        for (Type argumentType : Type.getArgumentTypes(methodDescriptor)) {
            addType(references, argumentType);
        }
        addType(references, Type.getReturnType(methodDescriptor));
    }

    private void addType(Set<String> references, Type type) {
        Type elementType = type;
        if (type.getSort() == Type.ARRAY) {
            elementType = type.getElementType();
        }
        if (elementType.getSort() == Type.OBJECT) {
            references.add(elementType.getInternalName());
        }
    }

    // the owner of a method call and the operand of a type instruction can be an array descriptor
    private void addInternalName(Set<String> references, String internalName) {
        if (internalName == null) {
            return;
        }
        if (internalName.startsWith("[")) {
            addType(references, Type.getType(internalName));
        } else {
            references.add(internalName);
        }
    }

    // Collects the class types of a generic signature. e.g. List<PluginType>
    private static class SignatureCollector extends SignatureVisitor {
        private final Set<String> references;
        private String internalName;

        private SignatureCollector(Set<String> references) {
            super(ASMVersion.VERSION);
            this.references = references;
        }

        @Override
        public void visitClassType(String name) {
            this.internalName = name;
            references.add(name);
        }

        @Override
        public void visitInnerClassType(String name) {
            this.internalName = this.internalName + '$' + name;
            references.add(this.internalName);
        }

        @Override
        public SignatureVisitor visitTypeArgument(char wildcard) {
            // The type argument has a class type of its own.
            return new SignatureCollector(references);
        }
    }
}
