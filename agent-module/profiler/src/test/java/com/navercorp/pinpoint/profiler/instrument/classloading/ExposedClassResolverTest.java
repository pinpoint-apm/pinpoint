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

import com.navercorp.pinpoint.profiler.instrument.AccessorAnalyzer;
import com.navercorp.pinpoint.profiler.instrument.GetterAnalyzer;
import com.navercorp.pinpoint.profiler.instrument.SetterAnalyzer;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAnnotationValue;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspect;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspectHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureBrokenGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureCatchException;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureConstants;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGenericGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGenericValue;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureInterceptor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureMarker;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureNotAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureReferenceAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureReferenceHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureSetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureTypeUse;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureUnused;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.File;
import java.util.HashSet;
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
        // the accessor, getter and setter, the field type of the accessor and its reference, the reference of the advice
        Assertions.assertEquals(names(FixtureGetter.class, FixtureSetter.class, FixtureAccessor.class,
                FixtureHolder.class, FixtureConstants.class, FixtureAspectHelper.class), index.getExposedClassNames());
    }

    @Test
    public void resolve_notExposed() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);

        PluginClassIndex index = resolve(pluginJar);

        Assertions.assertFalse(index.isExposed(FixtureInterceptor.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureHelper.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureUnused.class.getName()));
        Assertions.assertFalse(index.isExposed(FixtureNotAccessor.class.getName()));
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
    public void resolve_closure() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);

        PluginClassIndex index = resolve(pluginJar);

        // the exposed classes other than the accessor, getter and setter
        Assertions.assertEquals(names(FixtureHolder.class, FixtureConstants.class, FixtureAspectHelper.class), index.getClosureClassNames());
    }

    @Test
    public void resolve_catchAndAnnotation() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(FixtureReferenceAccessor.class, FixtureReferenceHolder.class,
                FixtureCatchException.class, FixtureMarker.class, FixtureAnnotationValue.class, FixtureUnused.class);

        PluginClassIndex index = resolve(pluginJar);

        // the exception type of the catch clause, the annotation and the class value of the annotation
        Assertions.assertEquals(names(FixtureReferenceAccessor.class, FixtureReferenceHolder.class,
                FixtureCatchException.class, FixtureMarker.class, FixtureAnnotationValue.class), index.getExposedClassNames());
    }

    @Test
    public void resolve_genericSignature() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(FixtureGenericGetter.class, FixtureGenericValue.class,
                FixtureTypeUse.class, FixtureUnused.class);

        PluginClassIndex index = resolve(pluginJar);

        // the type argument of the generic signature and the type annotation
        Assertions.assertEquals(names(FixtureGenericGetter.class, FixtureGenericValue.class, FixtureTypeUse.class), index.getExposedClassNames());
    }

    @Test
    public void resolve_adviceReferences() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);

        PluginClassIndex index = resolve(pluginJar);

        // the exposed classes that the body of the advice refers to
        Assertions.assertEquals(names(FixtureAspectHelper.class), index.getAdviceReferences(FixtureAspect.class.getName()));
        Assertions.assertTrue(index.getAdviceReferences(FixtureInterceptor.class.getName()).isEmpty());
    }

    @Test
    public void resolve_constantDynamic() throws Exception {
        // javac does not generate a dynamic constant for the fixture classes
        final String holderDescriptor = "Lgen/GenHolder;";
        ClassWriter accessor = new ClassWriter(0);
        accessor.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE, "gen/GenAccessor", null, "java/lang/Object", null);
        accessor.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_getHolder", "()" + holderDescriptor, null, null).visitEnd();
        accessor.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "_$PINPOINT$_setHolder", "(" + holderDescriptor + ")V", null, null).visitEnd();
        accessor.visitEnd();

        ClassWriter holder = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        holder.visit(Opcodes.V11, Opcodes.ACC_PUBLIC, "gen/GenHolder", null, "java/lang/Object", null);
        MethodVisitor value = holder.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "value", "()Ljava/lang/Object;", null, null);
        value.visitCode();
        Handle bootstrapMethod = new Handle(Opcodes.H_INVOKESTATIC, "gen/GenBootstrap", "bootstrap",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;Ljava/lang/Class;)Ljava/lang/Object;", false);
        value.visitLdcInsn(new ConstantDynamic("value", "Lgen/GenConstant;", bootstrapMethod, Type.getObjectType("gen/GenArgument")));
        value.visitInsn(Opcodes.ARETURN);
        value.visitMaxs(0, 0);
        value.visitEnd();
        holder.visitEnd();

        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            PluginJarFixture.addEntry(jar, "gen/GenAccessor.class", accessor.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenHolder.class", holder.toByteArray());
            PluginJarFixture.addEntry(jar, "gen/GenConstant.class", newEmptyClass("gen/GenConstant"));
            PluginJarFixture.addEntry(jar, "gen/GenBootstrap.class", newEmptyClass("gen/GenBootstrap"));
            PluginJarFixture.addEntry(jar, "gen/GenArgument.class", newEmptyClass("gen/GenArgument"));
            PluginJarFixture.addEntry(jar, "gen/GenUnused.class", newEmptyClass("gen/GenUnused"));
        }

        PluginClassIndex index = resolve(pluginJar);

        // the type, the bootstrap method and the argument of the dynamic constant
        Set<String> expected = new HashSet<>();
        expected.add("gen.GenAccessor");
        expected.add("gen.GenHolder");
        expected.add("gen.GenConstant");
        expected.add("gen.GenBootstrap");
        expected.add("gen.GenArgument");
        Assertions.assertEquals(expected, index.getExposedClassNames());
    }

    private byte[] newEmptyClass(String internalName) {
        ClassWriter classWriter = new ClassWriter(0);
        classWriter.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        classWriter.visitEnd();
        return classWriter.toByteArray();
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
