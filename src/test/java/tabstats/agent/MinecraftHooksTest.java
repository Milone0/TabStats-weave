package tabstats.agent;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import tabstats.event.GameHooks;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Against the classes of Minecraft 1.8.9. Lunar's own may differ; there, the log tells. */
class MinecraftHooksTest {
    private static byte[] minecraftClass(String name) throws IOException {
        ClassReader reader = new ClassReader(
                MinecraftHooksTest.class.getClassLoader().getResourceAsStream(name + ".class"));
        return reader.b;
    }

    /** "method descriptor -> hook descriptor" of every call to GameHooks in the class. */
    private static List<String> callsIn(byte[] classFile) {
        List<String> calls = new ArrayList<>();
        new ClassReader(classFile).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String called, boolean isInterface) {
                        if (owner.equals("tabstats/event/GameHooks")) {
                            calls.add(method + descriptor + " -> " + name + called);
                        }
                    }
                };
            }
        }, 0);
        return calls;
    }

    @Test
    void everyHookFindsItsPlaceExactlyOnce() throws IOException {
        for (MinecraftHooks.Hook hook : MinecraftHooks.ALL) {
            byte[] hooked = MinecraftHooks.apply(hook.owner, minecraftClass(hook.owner));
            assertNotNull(hooked, hook.toString());
            assertEquals(1, callsIn(hooked).stream()
                    .filter(call -> call.startsWith(hook.method + hook.descriptor + " -> " + hook.target + "("))
                    .count(), hook.toString());
        }
    }

    /** They only know each other by name, so the compiler does not notice when one is renamed. */
    @Test
    void everyCallFitsAMethodOfGameHooks() throws IOException {
        List<String> methods = new ArrayList<>();
        for (Method method : GameHooks.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers())) {
                methods.add(method.getName() + org.objectweb.asm.Type.getMethodDescriptor(method));
            }
        }

        for (MinecraftHooks.Hook hook : MinecraftHooks.ALL) {
            for (String call : callsIn(MinecraftHooks.apply(hook.owner, minecraftClass(hook.owner)))) {
                assertTrue(methods.contains(call.substring(call.indexOf("-> ") + 3)), call);
            }
        }
    }

    /** Weave puts its code behind the instruction after Mouse.next(), with nothing on the stack. */
    @Test
    void theJumpStaysBehindMouseNext() throws IOException {
        String minecraft = "net/minecraft/client/Minecraft";
        List<Integer> jumps = new ArrayList<>();
        new ClassReader(MinecraftHooks.apply(minecraft, minecraftClass(minecraft))).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                return !method.equals("runTick") ? null : new MethodVisitor(Opcodes.ASM9) {
                    private boolean behindNext;

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String called, boolean isInterface) {
                        this.behindNext = owner.equals("org/lwjgl/input/Mouse") && name.equals("next");
                    }

                    @Override
                    public void visitJumpInsn(int opcode, org.objectweb.asm.Label label) {
                        if (this.behindNext) {
                            jumps.add(opcode);
                        }
                        this.behindNext = false;
                    }
                };
            }
        }, 0);
        assertEquals(java.util.Collections.singletonList(Opcodes.IFEQ), jumps);
    }

    @Test
    void otherClassesStayAsTheyAre() throws IOException {
        assertNull(MinecraftHooks.apply("net/minecraft/client/gui/GuiChat", minecraftClass("net/minecraft/client/gui/GuiChat")));
    }

    /** As after an update of Lunar that renames something: no hook, but no exception and no broken class either. */
    @Test
    void aClassWithoutTheMethodStaysAsItIs() throws IOException {
        assertNull(MinecraftHooks.apply("net/minecraft/network/NetworkManager",
                minecraftClass("net/minecraft/client/gui/GuiChat")));
    }

    @Test
    void versionsAreComparedByNumber() {
        assertTrue(Launcher.compareVersions("1.10.0", "1.9.3") > 0);
        assertTrue(Launcher.compareVersions("1.7.1", "1.8.0") < 0);
        assertEquals(0, Launcher.compareVersions("1.8", "1.8.0"));
    }
}
