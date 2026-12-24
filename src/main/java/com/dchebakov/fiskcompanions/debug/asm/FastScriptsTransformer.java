package com.dchebakov.fiskcompanions.debug.asm;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.launchwrapper.IClassTransformer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Cuts about 50 s off every self-test launch. Fisk's animation script compiler steps through a script with
 * {@code nodes = nodes.subList(i + 1, size)} per line; on Java 8 each view wraps the previous one, so a read deep in a
 * long script goes through a thousand of them. Copying each view gives the same elements (the compiler only reads them)
 * at a constant cost.
 */
public class FastScriptsTransformer implements IClassTransformer {

    private static final String TARGET = "com.fiskmods.fsk.Script";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !TARGET.equals(transformedName)) {
            return bytes;
        }
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int patched = 0;
        for (MethodNode method : node.methods) {
            if (!"<init>".equals(method.name)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode && "subList".equals(((MethodInsnNode) insn).name)) {
                    method.instructions.insert(
                        insn,
                        new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            "com/dchebakov/fiskcompanions/debug/asm/FastScriptsTransformer",
                            "copy",
                            "(Ljava/util/List;)Ljava/util/List;",
                            false));
                    ++patched;
                }
            }
        }
        System.out.println("[fiskcompanions] fast script compiler for self-tests: " + patched + " views copied");
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** Called from the patched constructor. */
    public static <T> List<T> copy(List<T> view) {
        return new ArrayList<>(view);
    }
}
