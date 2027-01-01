package tabstats.agent;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The places in Minecraft that tell the mod what happens. Each one calls a method of the mod's
 * {@code tabstats.event.GameHooks}, which does the rest, so what is put into Minecraft stays tiny.
 *
 * <p>Names are the MCP ones, see {@link Lunar}. A hook that does not fit any more is left out and noted in the
 * log; the others keep working.
 */
final class MinecraftHooks {
    private static final String GAME_HOOKS = "tabstats/event/GameHooks";
    private static final String MINECRAFT = "net/minecraft/client/Minecraft";
    private static final String NETWORK_MANAGER = "net/minecraft/network/NetworkManager";
    private static final String PACKET = "Lnet/minecraft/network/Packet;";
    private static final String CHAT_LINE = "Lnet/minecraft/util/IChatComponent;";
    private static final String STRING = "Ljava/lang/String;";
    private static final String LISTENER = "Lio/netty/util/concurrent/GenericFutureListener;";

    static final List<Hook> ALL = Arrays.asList(
            new AtEnd(MINECRAFT, "startGame", "()V", "gameStarted"),
            new AtEnd(MINECRAFT, "runTick", "()V", "tick"),
            new InLoop(MINECRAFT, "runTick", "()V", "org/lwjgl/input/Mouse", "next", "()Z", "mouse"),
            new Cancellable("net/minecraft/client/gui/GuiNewChat", "printChatMessageWithOptionalDeletion",
                    "(" + CHAT_LINE + "I)V", 1, CHAT_LINE, "chatReceived"),
            new Cancellable("net/minecraft/client/entity/EntityPlayerSP", "sendChatMessage",
                    "(" + STRING + ")V", 1, STRING, "chatSent"),
            new Cancellable(NETWORK_MANAGER, "sendPacket", "(" + PACKET + ")V", 1, PACKET, "packetSent"),
            new Cancellable(NETWORK_MANAGER, "sendPacket", "(" + PACKET + LISTENER + "[" + LISTENER + ")V",
                    1, PACKET, "packetSent"),
            new Cancellable(NETWORK_MANAGER, "channelRead0", "(Lio/netty/channel/ChannelHandlerContext;" + PACKET + ")V",
                    2, PACKET, "packetReceived"));

    private MinecraftHooks() {
    }

    /** @return the class with its hooks, or null when it has none */
    static byte[] apply(String className, byte[] classFile) {
        List<Hook> hooks = new ArrayList<>();
        for (Hook hook : ALL) {
            if (hook.owner.equals(className)) {
                hooks.add(hook);
            }
        }
        if (hooks.isEmpty()) {
            return null;
        }

        List<Hook> done = new ArrayList<>();
        ClassReader reader = new ClassReader(classFile);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
                for (Hook hook : hooks) {
                    if (hook.method.equals(name) && hook.descriptor.equals(descriptor)) {
                        visitor = hook.insert(visitor, () -> done.add(hook));
                    }
                }
                return visitor;
            }
        }, 0);

        for (Hook hook : hooks) {
            AgentLog.info((done.contains(hook) ? "Hooked " : "MISSING ") + hook);
        }
        return done.isEmpty() ? null : writer.toByteArray();
    }

    abstract static class Hook {
        final String owner;
        final String method;
        final String descriptor;
        /** The method of GameHooks that is called. */
        final String target;

        Hook(String owner, String method, String descriptor, String target) {
            this.owner = owner;
            this.method = method;
            this.descriptor = descriptor;
            this.target = target;
        }

        /** @param inserted to be run once the call is in the method */
        abstract MethodVisitor insert(MethodVisitor next, Runnable inserted);

        @Override
        public String toString() {
            return this.target + ": " + this.owner + "." + this.method + this.descriptor;
        }
    }

    /** Calls {@code void target()} wherever the method returns. */
    private static final class AtEnd extends Hook {
        AtEnd(String owner, String method, String descriptor, String target) {
            super(owner, method, descriptor, target);
        }

        @Override
        MethodVisitor insert(MethodVisitor next, Runnable inserted) {
            return new MethodVisitor(Opcodes.ASM9, next) {
                @Override
                public void visitInsn(int opcode) {
                    if (opcode == Opcodes.RETURN) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, GAME_HOOKS, AtEnd.this.target, "()V", false);
                        inserted.run();
                    }
                    super.visitInsn(opcode);
                }
            };
        }
    }

    /**
     * For {@code while (call()) {...}}: puts {@code if (!target()) break;} at the beginning of the loop. The call and
     * the jump behind it stay together, as Weave puts its own code behind the two and the game would crash otherwise.
     */
    private static final class InLoop extends Hook {
        private final String calledOwner;
        private final String calledName;
        private final String calledDescriptor;

        InLoop(String owner, String method, String descriptor, String calledOwner, String calledName,
               String calledDescriptor, String target) {
            super(owner, method, descriptor, target);
            this.calledOwner = calledOwner;
            this.calledName = calledName;
            this.calledDescriptor = calledDescriptor;
        }

        @Override
        MethodVisitor insert(MethodVisitor next, Runnable inserted) {
            return new MethodVisitor(Opcodes.ASM9, next) {
                /** Whether what the call returned is still waiting to be used. */
                private boolean called;

                @Override
                public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                    super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                    this.called = owner.equals(InLoop.this.calledOwner) && name.equals(InLoop.this.calledName)
                            && descriptor.equals(InLoop.this.calledDescriptor);
                }

                @Override
                public void visitJumpInsn(int opcode, Label label) {
                    super.visitJumpInsn(opcode, label);
                    if (this.called && opcode == Opcodes.IFEQ) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, GAME_HOOKS, InLoop.this.target, "()Z", false);
                        super.visitJumpInsn(Opcodes.IFEQ, label);
                        inserted.run();
                    }
                    this.called = false;
                }

                @Override
                public void visitInsn(int opcode) {
                    this.called = false;
                    super.visitInsn(opcode);
                }

                @Override
                public void visitVarInsn(int opcode, int variable) {
                    this.called = false;
                    super.visitVarInsn(opcode, variable);
                }

                @Override
                public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                    this.called = false;
                    super.visitFieldInsn(opcode, owner, name, descriptor);
                }
            };
        }
    }

    /** Begins a void method with {@code if (target(argument)) return;}. */
    private static final class Cancellable extends Hook {
        private final int argumentSlot;
        private final String argumentType;

        Cancellable(String owner, String method, String descriptor, int argumentSlot, String argumentType, String target) {
            super(owner, method, descriptor, target);
            this.argumentSlot = argumentSlot;
            this.argumentType = argumentType;
        }

        @Override
        MethodVisitor insert(MethodVisitor next, Runnable inserted) {
            return new MethodVisitor(Opcodes.ASM9, next) {
                @Override
                public void visitCode() {
                    super.visitCode();
                    Label goOn = new Label();
                    super.visitVarInsn(Opcodes.ALOAD, Cancellable.this.argumentSlot);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, GAME_HOOKS, Cancellable.this.target,
                            "(" + Cancellable.this.argumentType + ")Z", false);
                    super.visitJumpInsn(Opcodes.IFEQ, goOn);
                    super.visitInsn(Opcodes.RETURN);
                    super.visitLabel(goOn);
                    super.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                    // Keeps this frame apart from one the method may begin with itself
                    super.visitInsn(Opcodes.NOP);
                    inserted.run();
                }
            };
        }
    }
}
