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
import com.navercorp.pinpoint.profiler.instrument.AccessorAnalyzer;
import com.navercorp.pinpoint.profiler.instrument.GetterAnalyzer;
import com.navercorp.pinpoint.profiler.instrument.SetterAnalyzer;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspect;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspectHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureBrokenGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureConstants;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGenericGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGenericValue;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureInterceptor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureNotAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureReferenceAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureReferenceHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureSetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureTypeUse;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureUnused;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureViolationAspect;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * @author jaehong.kim
 */
public class ExposedClassResolverTest {

    private final ExposedClassResolver resolver = new ExposedClassResolver();

    @Test
    public void resolve() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertEquals(names(PluginJarFixture.PLUGIN_CLASSES), index.getClassNames());
        // the accessor, getter and setter only
        Assertions.assertEquals(names(FixtureGetter.class, FixtureSetter.class, FixtureAccessor.class), index.getExposedClassNames());
        Assertions.assertTrue(index.getViolationMap().isEmpty());
    }

    @Test
    public void resolve_notExposed() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertFalse(index.isExposed(FixtureInterceptor.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureHelper.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureUnused.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureNotAccessor.class.getName()));
        // the class that an interceptor refers to
        Assertions.assertFalse(index.isExposed(FixtureHolder.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureAspectHelper.class.getName()));
        // the advice class is read as a resource
        Assertions.assertFalse(index.isExposed(FixtureAspect.class.getName()));
    }

    @Test
    public void resolve_sameAsAnalyzer() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(FixtureGetter.class, FixtureSetter.class, FixtureAccessor.class,
                FixtureHolder.class, FixtureConstants.class, FixtureBrokenGetter.class, FixtureNotAccessor.class);

        PluginClassIndex index = resolve(pluginJar);

        // an interface accepted by an analyzer is exposed
        GetterAnalyzer.instance().analyze(FixtureGetter.class);
        Assertions.assertTrue(index.isExposed(FixtureGetter.class.getName()));
        GetterAnalyzer.instance().analyze(FixtureBrokenGetter.class);
        Assertions.assertTrue(index.isExposed(FixtureBrokenGetter.class.getName()));
        SetterAnalyzer.instance().analyze(FixtureSetter.class);
        Assertions.assertTrue(index.isExposed(FixtureSetter.class.getName()));
        AccessorAnalyzer.instance().analyze(FixtureAccessor.class);
        Assertions.assertTrue(index.isExposed(FixtureAccessor.class.getName()));

        // an interface rejected by all analyzers is not exposed
        Assertions.assertThrows(IllegalArgumentException.class, () -> GetterAnalyzer.instance().analyze(FixtureNotAccessor.class));
        Assertions.assertThrows(IllegalArgumentException.class, () -> SetterAnalyzer.instance().analyze(FixtureNotAccessor.class));
        Assertions.assertThrows(IllegalArgumentException.class, () -> AccessorAnalyzer.instance().analyze(FixtureNotAccessor.class));
        Assertions.assertFalse(index.isExposed(FixtureNotAccessor.class.getName()));
    }

    @Test
    public void resolve_exposeAll() throws Exception {
        // a class of the plugin jar cannot be parsed
        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            PluginJarFixture.addEntry(jar, PluginJarFixture.toEntryName(FixtureInterceptor.class), PluginJarFixture.readClass(FixtureInterceptor.class));
            PluginJarFixture.addEntry(jar, PluginJarFixture.toEntryName(FixtureHelper.class), PluginJarFixture.readClass(FixtureHelper.class));
            PluginJarFixture.addEntry(jar, "invalid/Invalid.class", new byte[]{1, 2, 3, 4});
        }

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertTrue(index.isExposed(FixtureInterceptor.class.getName()));
        Assertions.assertTrue(index.isExposed(FixtureHelper.class.getName()));
        Assertions.assertEquals(index.getClassNames(), index.getExposedClassNames());
    }

    @Test
    public void resolve_violation_accessor() throws Exception {
        File pluginJar = newPluginJar(FixtureReferenceAccessor.class, FixtureReferenceHolder.class);

        PluginClassIndex index = resolve(pluginJar);

        // The field type is a class of the plugin jar, so the accessor is not exposed.
        Assertions.assertFalse(index.isExposed(FixtureReferenceAccessor.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureReferenceHolder.class.getName()));
        Assertions.assertEquals(names(FixtureReferenceHolder.class), index.getViolations(FixtureReferenceAccessor.class.getName()));
        // the others are not affected
        Assertions.assertEquals(names(FixtureReferenceAccessor.class), index.getViolationMap().keySet());
        Assertions.assertEquals(names(FixtureGetter.class, FixtureSetter.class, FixtureAccessor.class), index.getExposedClassNames());
    }

    @Test
    public void resolve_violation_genericSignature() throws Exception {
        File pluginJar = newPluginJar(FixtureGenericGetter.class, FixtureGenericValue.class, FixtureTypeUse.class);

        PluginClassIndex index = resolve(pluginJar);

        // the type argument of the generic signature and the type annotation
        Assertions.assertFalse(index.isExposed(FixtureGenericGetter.class.getName()));
        Assertions.assertEquals(names(FixtureGenericValue.class, FixtureTypeUse.class), index.getViolations(FixtureGenericGetter.class.getName()));
    }

    @Test
    public void resolve_violation_advice() throws Exception {
        File pluginJar = newPluginJar(FixtureViolationAspect.class);

        PluginClassIndex index = resolve(pluginJar);

        // the class that the body of the advice refers to
        Assertions.assertEquals(names(FixtureAspectHelper.class), index.getViolations(FixtureViolationAspect.class.getName()));
        Assertions.assertTrue(index.getViolations(FixtureAspect.class.getName()).isEmpty());
        Assertions.assertFalse(index.isExposed(FixtureAspectHelper.class.getName()));
    }

    @Test
    public void resolve_violation_superInterface() throws Exception {
        // gen.GenChild extends gen.GenParent. gen.GenParent is rejected, so the target class loader cannot see it.
        ClassWriter parent = newInterface("gen/GenParent", null);
        parent.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_getHolder", "()Lgen/GenHolder;", null, null).visitEnd();
        parent.visitEnd();
        ClassWriter child = newInterface("gen/GenChild", "gen/GenParent");
        child.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_getName", "()Ljava/lang/String;", null, null).visitEnd();
        child.visitEnd();

        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            PluginJarFixture.addEntry(jar, "gen/GenParent.class", parent.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenChild.class", child.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenHolder.class", newEmptyClass("gen/GenHolder"));
        }

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertTrue(index.getExposedClassNames().isEmpty());
        Assertions.assertEquals(Collections.singleton("gen.GenHolder"), index.getViolations("gen.GenParent"));
        Assertions.assertEquals(Collections.singleton("gen.GenParent"), index.getViolations("gen.GenChild"));
    }

    @Test
    public void resolve_violation_stringConstant() throws Exception {
        // The advice refers to gen.GenHelper by its name. e.g. Class.forName()
        // The long and double constants take two entries of the constant pool.
        ClassWriter advice = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        advice.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "gen/GenAdvice", null, "java/lang/Object", null);
        advice.visitAnnotation(Type.getDescriptor(Aspect.class), false).visitEnd();
        MethodVisitor method = advice.visitMethod(Opcodes.ACC_PRIVATE, "helper", "()Ljava/lang/String;", null, null);
        method.visitCode();
        method.visitLdcInsn(Long.valueOf(123456789012L));
        method.visitInsn(Opcodes.POP2);
        method.visitLdcInsn(Double.valueOf(1.5D));
        method.visitInsn(Opcodes.POP2);
        method.visitLdcInsn("gen.GenHelper");
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        advice.visitEnd();

        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            PluginJarFixture.addEntry(jar, "gen/GenAdvice.class", advice.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenHelper.class", newEmptyClass("gen/GenHelper"));
            PluginJarFixture.addEntry(jar, "gen/GenUnused.class", newEmptyClass("gen/GenUnused"));
        }

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertEquals(Collections.singleton("gen.GenHelper"), index.getViolations("gen.GenAdvice"));
        Assertions.assertTrue(index.isAdviceViolation("gen.GenAdvice"));
    }

    @Test
    public void resolve_violation_nestedInterface() throws Exception {
        // gen.GenOuter$Accessor is declared in gen.GenOuter. Class.getDeclaringClass() of the accessor resolves gen.GenOuter.
        ClassWriter accessor = newInterface("gen/GenOuter$Accessor", null);
        accessor.visitInnerClass("gen/GenOuter$Accessor", "gen/GenOuter", "Accessor", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE);
        accessor.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_getName", "()Ljava/lang/String;", null, null).visitEnd();
        accessor.visitEnd();

        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            PluginJarFixture.addEntry(jar, "gen/GenOuter$Accessor.class", accessor.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenOuter.class", newEmptyClass("gen/GenOuter"));
        }

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertFalse(index.isExposed("gen.GenOuter$Accessor"));
        Assertions.assertEquals(Collections.singleton("gen.GenOuter"), index.getViolations("gen.GenOuter$Accessor"));
        Assertions.assertFalse(index.isAdviceViolation("gen.GenOuter$Accessor"));
    }

    @Test
    public void resolve_similarName() throws Exception {
        // gen.Value is a class of the plugin jar. gen.ValueType and gen.Value$Inner are not.
        ClassWriter getter = newInterface("gen/GenGetter", null);
        getter.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_getValue", "()Lgen/ValueType;", null, null).visitEnd();
        getter.visitEnd();
        ClassWriter setter = newInterface("gen/GenSetter", null);
        setter.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_setValue", "(Lgen/Value$Inner;)V", null, null).visitEnd();
        setter.visitEnd();

        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            PluginJarFixture.addEntry(jar, "gen/GenGetter.class", getter.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenSetter.class", setter.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/Value.class", newEmptyClass("gen/Value"));
        }

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertTrue(index.getViolationMap().isEmpty());
        Assertions.assertTrue(index.isExposed("gen.GenGetter"));
        Assertions.assertTrue(index.isExposed("gen.GenSetter"));
    }

    private ClassWriter newInterface(String internalName, String superInterface) {
        ClassWriter classWriter = new ClassWriter(0);
        String[] interfaces = null;
        if (superInterface != null) {
            interfaces = new String[]{superInterface};
        }
        classWriter.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE, internalName, null, "java/lang/Object", interfaces);
        return classWriter;
    }

    private byte[] newEmptyClass(String internalName) {
        ClassWriter classWriter = new ClassWriter(0);
        classWriter.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        classWriter.visitEnd();
        return classWriter.toByteArray();
    }

    // the classes of the plugin jar and the others
    private File newPluginJar(Class<?>... classes) throws Exception {
        List<Class<?>> pluginClasses = new ArrayList<>(Arrays.asList(PluginJarFixture.PLUGIN_CLASSES));
        pluginClasses.addAll(Arrays.asList(classes));
        return PluginJarFixture.newPluginJar(pluginClasses.toArray(new Class<?>[0]));
    }

    private PluginClassIndex resolve(File pluginJar) throws Exception {
        try (JarFile jarFile = new JarFile(pluginJar)) {
            return resolver.resolve(jarFile);
        }
    }

    private Set<String> names(Class<?>... classes) {
        Set<String> names = new HashSet<>();
        for (Class<?> clazz : classes) {
            names.add(clazz.getName());
        }
        return names;
    }
}
