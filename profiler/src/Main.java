package smoothdrive;

import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import net.bytebuddy.jar.asm.*;

// ZombieBuddy 2.3.4 invokes this hook before installing its method advice.
public final class Main implements ClassFileTransformer {
    static final String TARGET="zombie/iso/IsoChunk";
    private static boolean installed;
    public static synchronized void main(String[] args) {
        if (installed) return;
        try {
            // ZB has no public call-site hook. Reuse the already approved agent.
            var field=Class.forName("me.zed_0xff.zombie_buddy.Loader").getDeclaredField("g_instrumentation");
            field.setAccessible(true);
            var inst=(Instrumentation)field.get(null);
            var transformer=new Main();
            Animals.index(TARGET);
            inst.addTransformer(transformer,true);
            try {
                for (Class<?> c:inst.getAllLoadedClasses())
                    if (c.getName().equals("zombie.iso.IsoChunk") || Animals.index(c.getName().replace('.','/'))>=0
                        || Loot.index(c.getName().replace('.','/'))>=0
                        || LuaEvents.matches(c.getName().replace('.','/'))) inst.retransformClasses(c);
                installed=true;
            } catch (Throwable t) {
                inst.removeTransformer(transformer);
                throw t;
            }
        } catch (Throwable t) { System.err.println("[SmoothDrive] Stage hooks unavailable: "+t); }
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> type,
                                      ProtectionDomain domain,byte[] bytes) {
        try {
            if (!TARGET.equals(name)) {
                if (LuaEvents.matches(name)) return LuaEvents.transform(bytes);
                int k=Animals.index(name);
                if (k>=0) return Animals.transform(k,bytes);
                int j=Loot.index(name);
                return j<0 ? null : Loot.transform(j,bytes);
            }
            var sites=new ArrayList<String>();
            var reader=new ClassReader(bytes);
            var writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM9,writer) {
                @Override public MethodVisitor visitMethod(int access,String method,String desc,
                                                            String sig,String[] errors) {
                    var base=super.visitMethod(access,method,desc,sig,errors);
                    if (!method.equals("doLoadGridsquare") || !desc.equals("()V")) return base;
                    return new MethodVisitor(Opcodes.ASM9,base) {
                        String event="";
                        @Override public void visitLdcInsn(Object v) {
                            if ("LoadChunk".equals(v)||"LoadGridsquare".equals(v)) event="."+v;
                            super.visitLdcInsn(v);
                        }
                        @Override public void visitMethodInsn(int op,String owner,String fn,String d,boolean itf) {
                            if (fn.equals("<init>") || owner.startsWith("smoothdrive/")) {
                                super.visitMethodInsn(op,owner,fn,d,itf);
                                return;
                            }
                            int id=sites.size();
                            String label=owner.replace('/','.')+"."+fn;
                            if (fn.equals("triggerEvent")) label+=event;
                            sites.add(label);
                            // Arguments and return values stay on the operand stack.
                            mv.visitLdcInsn(id);
                            mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/Stages","before","(I)V",false);
                            super.visitMethodInsn(op,owner,fn,d,itf);
                            mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/Stages","after","()V",false);
                        }
                    };
                }
            },0);
            if (sites.isEmpty()) throw new IllegalStateException("No call sites");
            byte[] result=writer.toByteArray();
            Stages.names=sites.toArray(String[]::new);
            System.out.println("[SmoothDrive] doLoadGridsquare call sites: "+sites.size());
            return result;
        } catch (Throwable t) {
            System.err.println("[SmoothDrive] Could not profile chunk internals: "+t);
            return null;
        }
    }
}


