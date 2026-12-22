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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Finds the classes of a plugin jar that the target class loader must see by name.
 * They are the interfaces that InstrumentClass.addField(), addGetter() and addSetter() accept. The target class implements them.
 * The other classes are loaded by a class loader whose parent is the target class loader.
 * <p>
 * The target class loader resolves the classes that an exposed interface and an advice(@Aspect) refer to.
 * The body of the advice is copied into the target class.
 * So they must not refer to a class of the plugin jar that is not exposed.
 * The one that does is reported and not applied to the target class.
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
            final PluginClassIndex pluginClassIndex = resolve(jarFile, classNames);
            if (!pluginClassIndex.getViolationMap().isEmpty()) {
                logger.warn("The accessor or the advice refers to a class of the plugin jar that the target class loader cannot see. It is not applied to the target class. " +
                        "Use a type that the target class loader sees, e.g. java.lang.Object or a type of pinpoint-bootstrap. jarFile:{} violations:{}", jarFile.getName(), pluginClassIndex.getViolationMap());
            }
            return pluginClassIndex;
        } catch (Exception e) {
            // The classes are defined into the target class loader, if the plugin jar cannot be analyzed.
            logger.warn("Failed to resolve the exposed classes. Expose all classes of the plugin jar. jarFile:{} Caused by:{}", jarFile.getName(), e.getMessage(), e);
            return PluginClassIndex.exposeAll(classNames);
        }
    }

    private PluginClassIndex resolve(JarFile jarFile, Set<String> classNames) throws IOException {
        // key : class name, value : the Utf8 constants of the class file
        final Map<String, List<String>> accessorMap = new HashMap<>();
        final Map<String, List<String>> adviceMap = new HashMap<>();
        final Enumeration<JarEntry> entries = jarFile.entries();
        while (entries.hasMoreElements()) {
            final JarEntry jarEntry = entries.nextElement();
            if (toClassName(jarEntry.getName()) == null) {
                continue;
            }
            final byte[] classBinary = read(jarFile, jarEntry);
            final ClassNode classNode = new ClassNode();
            final ClassReader classReader = new ClassReader(classBinary);
            // The declaration is enough.
            classReader.accept(classNode, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            final String className = classNode.name.replace('/', '.');
            if (isAccessorShape(classNode)) {
                accessorMap.put(className, readUtf8Constants(classBinary));
            } else if (isAspect(classNode)) {
                // The advice class is not loaded. It is read as a resource.
                adviceMap.put(className, readUtf8Constants(classBinary));
            }
        }

        final Set<String> exposedClassNames = new HashSet<>(accessorMap.keySet());
        // key : the class that breaks the rule, value : the classes that the target class loader cannot see
        final Map<String, Set<String>> violationMap = new HashMap<>();
        final Set<String> adviceViolationClassNames = new HashSet<>();
        // An interface that refers to a rejected interface is rejected too. e.g. the super interface
        boolean rejected = true;
        while (rejected) {
            rejected = false;
            for (Map.Entry<String, List<String>> entry : accessorMap.entrySet()) {
                final String className = entry.getKey();
                if (!exposedClassNames.contains(className)) {
                    continue;
                }
                final Set<String> references = findReferences(className, entry.getValue(), classNames, exposedClassNames);
                if (!references.isEmpty()) {
                    exposedClassNames.remove(className);
                    violationMap.put(className, references);
                    rejected = true;
                }
            }
        }
        for (Map.Entry<String, List<String>> entry : adviceMap.entrySet()) {
            final Set<String> references = findReferences(entry.getKey(), entry.getValue(), classNames, exposedClassNames);
            if (!references.isEmpty()) {
                violationMap.put(entry.getKey(), references);
                adviceViolationClassNames.add(entry.getKey());
            }
        }
        return new PluginClassIndex(classNames, exposedClassNames, violationMap, adviceViolationClassNames);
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

    private byte[] read(JarFile jarFile, JarEntry jarEntry) throws IOException {
        final InputStream inputStream = jarFile.getInputStream(jarEntry);
        try {
            return IOUtils.toByteArray(inputStream);
        } finally {
            IOUtils.closeQuietly(inputStream);
        }
    }

    /**
     * The classes of the plugin jar, other than the exposed classes, that the class file refers to.
     * Every symbolic reference of a class file is an Utf8 constant of its constant pool:
     * a class name, a descriptor, a generic signature, an annotation and a string.
     * A name that is only a part of a constant is found too. The check is not missed, it can be excessive.
     */
    private Set<String> findReferences(String className, List<String> utf8Constants, Set<String> classNames, Set<String> exposedClassNames) {
        final Set<String> references = new TreeSet<>();
        for (String reference : classNames) {
            if (reference.equals(className) || exposedClassNames.contains(reference)) {
                continue;
            }
            final String internalName = reference.replace('.', '/');
            for (String utf8Constant : utf8Constants) {
                // a.b.C : the name in a string. e.g. Class.forName()
                if (contains(utf8Constant, internalName) || contains(utf8Constant, reference)) {
                    references.add(reference);
                    break;
                }
            }
        }
        return references;
    }

    private boolean contains(String text, String name) {
        int index = text.indexOf(name);
        while (index != -1) {
            final int end = index + name.length();
            // a/b/CD and a/b/C$1 are the other classes
            if (end == text.length() || !Character.isJavaIdentifierPart(text.charAt(end))) {
                return true;
            }
            index = text.indexOf(name, index + 1);
        }
        return false;
    }

    /**
     * The Utf8 constants of the constant pool. JVMS 4.4
     */
    List<String> readUtf8Constants(byte[] classBinary) throws IOException {
        final List<String> utf8Constants = new ArrayList<>();
        final DataInputStream in = new DataInputStream(new ByteArrayInputStream(classBinary));
        // magic, minor_version, major_version
        skip(in, 8);
        final int constantPoolCount = in.readUnsignedShort();
        for (int i = 1; i < constantPoolCount; i++) {
            final int tag = in.readUnsignedByte();
            switch (tag) {
                case 1: // Utf8
                    utf8Constants.add(in.readUTF());
                    break;
                case 3: // Integer
                case 4: // Float
                case 9: // Fieldref
                case 10: // Methodref
                case 11: // InterfaceMethodref
                case 12: // NameAndType
                case 17: // Dynamic
                case 18: // InvokeDynamic
                    skip(in, 4);
                    break;
                case 5: // Long
                case 6: // Double
                    skip(in, 8);
                    // takes two entries
                    i++;
                    break;
                case 7: // Class
                case 8: // String
                case 16: // MethodType
                case 19: // Module
                case 20: // Package
                    skip(in, 2);
                    break;
                case 15: // MethodHandle
                    skip(in, 3);
                    break;
                default:
                    throw new IOException("Unknown constant pool tag " + tag);
            }
        }
        return utf8Constants;
    }

    private void skip(DataInputStream in, int length) throws IOException {
        if (in.skipBytes(length) != length) {
            throw new IOException("Unexpected end of the class file");
        }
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
}
