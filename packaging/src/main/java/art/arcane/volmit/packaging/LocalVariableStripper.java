package art.arcane.volmit.packaging;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import proguard.classfile.Clazz;
import proguard.classfile.Member;
import proguard.classfile.Method;
import proguard.classfile.ProgramClass;
import proguard.classfile.ProgramMember;
import proguard.classfile.ProgramMethod;
import proguard.classfile.attribute.Attribute;
import proguard.classfile.attribute.CodeAttribute;
import proguard.classfile.attribute.UnknownAttribute;
import proguard.classfile.attribute.visitor.AllAttributeVisitor;
import proguard.classfile.attribute.visitor.AttributeVisitor;
import proguard.classfile.editor.AttributesEditor;
import proguard.classfile.editor.ConstantPoolShrinker;
import proguard.classfile.editor.ConstantPoolSorter;
import proguard.classfile.io.ProgramClassReader;
import proguard.classfile.io.ProgramClassWriter;
import proguard.classfile.visitor.MemberVisitor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class LocalVariableStripper {
    private static final String LOCAL_VARIABLES = "LocalVariableTable";
    private static final String LOCAL_VARIABLE_TYPES = "LocalVariableTypeTable";
    private static final String PARAMETERS = "MethodParameters";
    // ASM's write order: it compresses better than the javac order ProGuard keeps (StackMapTable before
    // LineNumberTable, InnerClasses first). Attributes not listed keep their place after the listed ones.
    private static final List<String> CLASS_ORDER = List.of("InnerClasses", "EnclosingMethod", "Synthetic",
            "Signature", "SourceFile", "SourceDebugExtension", "Deprecated", "RuntimeVisibleAnnotations",
            "RuntimeInvisibleAnnotations", "RuntimeVisibleTypeAnnotations", "RuntimeInvisibleTypeAnnotations",
            "BootstrapMethods", "Module", "ModulePackages", "ModuleMainClass", "NestHost", "NestMembers",
            "PermittedSubclasses", "Record");
    private static final List<String> FIELD_ORDER = List.of("ConstantValue", "Synthetic", "Signature", "Deprecated",
            "RuntimeVisibleAnnotations", "RuntimeInvisibleAnnotations", "RuntimeVisibleTypeAnnotations",
            "RuntimeInvisibleTypeAnnotations");
    private static final List<String> METHOD_ORDER = List.of("Code", "Exceptions", "Synthetic", "Signature",
            "Deprecated", "RuntimeVisibleAnnotations", "RuntimeInvisibleAnnotations",
            "RuntimeVisibleParameterAnnotations", "RuntimeInvisibleParameterAnnotations",
            "RuntimeVisibleTypeAnnotations", "RuntimeInvisibleTypeAnnotations", "AnnotationDefault", PARAMETERS);
    private static final List<String> CODE_ORDER = List.of("StackMapTable", "LineNumberTable", "LocalVariableTable",
            "LocalVariableTypeTable", "RuntimeVisibleTypeAnnotations", "RuntimeInvisibleTypeAnnotations");

    private LocalVariableStripper() {
    }

    /**
     * Removes local variable tables and, when {@code parameterNames} is set, MethodParameters tables. A method keeps its
     * parameter names when one of its parameters carries an annotation named in {@code parameterNameAnnotations}: an
     * internal class name or its trailing path segments, such as {@code director/annotations/Param}. A class with nothing
     * to remove comes back as the same array.
     */
    public static byte[] strip(byte[] original, boolean localVariables, boolean parameterNames,
                               Set<String> parameterNameAnnotations) throws IOException {
        return rewrite(original, localVariables, parameterNames, parameterNameAnnotations, false);
    }

    /**
     * {@link #strip} that also rewrites classes with nothing to remove, so every class gets the same pool and attribute
     * order and a jar of them compresses alike. A class with nothing to remove and attributes that cannot be rewritten
     * comes back as the same array.
     */
    public static byte[] normalize(byte[] original, boolean localVariables, boolean parameterNames,
                                   Set<String> parameterNameAnnotations) throws IOException {
        return rewrite(original, localVariables, parameterNames, parameterNameAnnotations, true);
    }

    private static byte[] rewrite(byte[] original, boolean localVariables, boolean parameterNames,
                                  Set<String> parameterNameAnnotations, boolean everyClass) throws IOException {
        try {
            ClassReader reader = new ClassReader(original);
            Set<String> namedMethods = parameterNames && !parameterNameAnnotations.isEmpty()
                    ? namedMethods(reader, parameterNameAnnotations) : Set.of();
            boolean tables = carriesTables(reader, original.length, localVariables, parameterNames, namedMethods);
            if (!tables && !everyClass) {
                return original;
            }
            ProgramClass type = new ProgramClass();
            type.accept(new ProgramClassReader(new DataInputStream(new ByteArrayInputStream(original))));
            Set<String> unknownAttributes = unknownAttributes(type);
            if (!unknownAttributes.isEmpty()) {
                if (!tables) {
                    return original;
                }
                throw new IOException("Cannot rewrite debug metadata in " + reader.getClassName()
                        + " with unknown attributes: " + unknownAttributes);
            }
            type.methodsAccept(new TableRemover(localVariables, parameterNames, namedMethods));
            orderAttributes(type);
            // The ProGuard shrink leaves pools in this order; it compresses better than javac's or ASM's.
            type.accept(new ConstantPoolShrinker());
            type.accept(new ConstantPoolSorter());
            ByteArrayOutputStream output = new ByteArrayOutputStream(original.length);
            try (DataOutputStream data = new DataOutputStream(output)) {
                type.accept(new ProgramClassWriter(data));
            }
            return output.toByteArray();
        } catch (RuntimeException failure) {
            throw new IOException("Invalid class while stripping debug metadata.", failure);
        }
    }

    private static void orderAttributes(ProgramClass type) {
        sortAttributes(type, type.attributes, type.u2attributesCount, CLASS_ORDER);
        for (ProgramMember field : type.fields) {
            sortAttributes(type, field.attributes, field.u2attributesCount, FIELD_ORDER);
        }
        for (ProgramMember method : type.methods) {
            sortAttributes(type, method.attributes, method.u2attributesCount, METHOD_ORDER);
            for (int index = 0; index < method.u2attributesCount; index++) {
                if (method.attributes[index] instanceof CodeAttribute code) {
                    sortAttributes(type, code.attributes, code.u2attributesCount, CODE_ORDER);
                }
            }
        }
    }

    private static void sortAttributes(Clazz owner, Attribute[] attributes, int count, List<String> order) {
        Arrays.sort(attributes, 0, count, Comparator.comparingInt((Attribute attribute) -> {
            int rank = order.indexOf(attribute.getAttributeName(owner));
            return rank < 0 ? order.size() : rank;
        }));
    }

    private static Set<String> unknownAttributes(ProgramClass type) {
        Set<String> names = new LinkedHashSet<>();
        type.accept(new AllAttributeVisitor(true, new AttributeVisitor() {
            @Override
            public void visitAnyAttribute(Clazz owner, Attribute attribute) {
            }

            @Override
            public void visitUnknownAttribute(Clazz owner, UnknownAttribute attribute) {
                names.add(attribute.getAttributeName(owner));
            }
        }));
        return names;
    }

    /** Name plus descriptor of every method that has a MethodParameters table and an annotated parameter that keeps it. */
    private static Set<String> namedMethods(ClassReader reader, Set<String> annotations) {
        Set<String> named = new HashSet<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                String key = name + descriptor;
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitParameterAnnotation(int parameter, String annotation, boolean visible) {
                        if (namesParameters(annotation, annotations)) {
                            named.add(key);
                        }
                        return null;
                    }
                };
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return named;
    }

    private static boolean namesParameters(String descriptor, Set<String> annotations) {
        for (String annotation : annotations) {
            if (descriptor.equals("L" + annotation + ";") || descriptor.endsWith("/" + annotation + ";")) {
                return true;
            }
        }
        return false;
    }

    private static boolean carriesTables(ClassReader reader, int length, boolean localVariables, boolean parameterNames,
                                         Set<String> namedMethods) throws IOException {
        char[] characters = new char[reader.getMaxStringLength()];
        int position = reader.header + 6;
        position += 2 + reader.readUnsignedShort(position) * 2;
        int fields = reader.readUnsignedShort(position);
        position += 2;
        for (int field = 0; field < fields; field++) {
            position = skipMember(reader, position, length);
        }
        int methods = reader.readUnsignedShort(position);
        position += 2;
        for (int method = 0; method < methods; method++) {
            String key = reader.readUTF8(position + 2, characters) + reader.readUTF8(position + 4, characters);
            int attributes = reader.readUnsignedShort(position + 6);
            position += 8;
            for (int attribute = 0; attribute < attributes; attribute++) {
                int end = attributeEnd(reader, position, length);
                String name = reader.readUTF8(position, characters);
                if (parameterNames && PARAMETERS.equals(name) && !namedMethods.contains(key)
                        || localVariables && "Code".equals(name)
                        && codeHasLocalTables(reader, position + 6, end, characters)) {
                    return true;
                }
                position = end;
            }
        }
        return false;
    }

    private static int skipMember(ClassReader reader, int position, int length) throws IOException {
        int attributes = reader.readUnsignedShort(position + 6);
        position += 8;
        for (int attribute = 0; attribute < attributes; attribute++) {
            position = attributeEnd(reader, position, length);
        }
        return position;
    }

    private static boolean codeHasLocalTables(ClassReader reader, int position, int end, char[] characters)
            throws IOException {
        int codeLength = reader.readInt(position + 4);
        if (codeLength < 0 || codeLength > end - position - 8) {
            throw new IOException("Invalid class code length.");
        }
        position += 8 + codeLength;
        position += 2 + reader.readUnsignedShort(position) * 8;
        int attributes = reader.readUnsignedShort(position);
        position += 2;
        for (int attribute = 0; attribute < attributes; attribute++) {
            int next = attributeEnd(reader, position, end);
            String name = reader.readUTF8(position, characters);
            if (LOCAL_VARIABLES.equals(name) || LOCAL_VARIABLE_TYPES.equals(name)) {
                return true;
            }
            position = next;
        }
        return false;
    }

    private static int attributeEnd(ClassReader reader, int position, int limit) throws IOException {
        if (position < 0 || position > limit - 6) {
            throw new IOException("Invalid class attribute offset.");
        }
        int size = reader.readInt(position + 2);
        if (size < 0 || size > limit - position - 6) {
            throw new IOException("Invalid class attribute length.");
        }
        return position + 6 + size;
    }

    private static void deleteAll(AttributesEditor editor, String name) {
        while (editor.findAttribute(name) != null) {
            editor.deleteAttribute(name);
        }
    }

    private record TableRemover(boolean localVariables, boolean parameterNames, Set<String> namedMethods)
            implements MemberVisitor, AttributeVisitor {
        @Override
        public void visitAnyMember(Clazz owner, Member member) {
        }

        @Override
        public void visitProgramMethod(ProgramClass owner, ProgramMethod method) {
            if (parameterNames && !namedMethods.contains(method.getName(owner) + method.getDescriptor(owner))) {
                deleteAll(new AttributesEditor(owner, method, false), PARAMETERS);
            }
            if (localVariables) {
                method.attributesAccept(owner, this);
            }
        }

        @Override
        public void visitAnyAttribute(Clazz owner, Attribute attribute) {
        }

        @Override
        public void visitCodeAttribute(Clazz owner, Method method, CodeAttribute code) {
            AttributesEditor editor = new AttributesEditor((ProgramClass) owner, (ProgramMethod) method, code, false);
            deleteAll(editor, LOCAL_VARIABLES);
            deleteAll(editor, LOCAL_VARIABLE_TYPES);
        }
    }
}
