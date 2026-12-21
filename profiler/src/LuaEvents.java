package smoothdrive;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.bytebuddy.jar.asm.*;
import se.krka.kahlua.integration.LuaCaller;
import se.krka.kahlua.vm.KahluaThread;
import se.krka.kahlua.vm.LuaClosure;

public final class LuaEvents {
    static final String TYPE="zombie/Lua/Event";
    static final long SLOW_NS=2_000_000L;
    static final class Stat {
        final String file,function; long calls,total,max,slow;
        Stat(String file,String function) { this.file=file; this.function=function; }
    }
    static final ConcurrentHashMap<String,ConcurrentHashMap<Object,Stat>> events=new ConcurrentHashMap<>();
    static final ThreadLocal<String[]> stack=ThreadLocal.withInitial(()->new String[34]);
    static volatile Path target;
    static volatile boolean started;

    static boolean matches(String name) { return TYPE.equals(name); }

    public static void enter(String name) {
        String[] s=stack.get();
        int depth=s[0]==null ? 0 : Integer.parseInt(s[0]);
        if (depth>=30) depth=0;
        s[1+depth]=name;
        s[0]=Integer.toString(depth+1);
    }
    public static void leave() {
        String[] s=stack.get();
        int depth=s[0]==null ? 0 : Integer.parseInt(s[0]);
        if (depth>0) s[0]=Integer.toString(depth-1);
    }

    public static void call(LuaCaller caller,KahluaThread thread,Object closure,Object[] args) {
        long start=System.nanoTime();
        try { caller.protectedCallVoid(thread,closure,args); }
        finally {
            long cost=System.nanoTime()-start;
            try { record(closure,cost); } catch (Throwable ignored) {}
        }
    }

    static void record(Object closure,long cost) {
        if (!started) start();
        String[] s=stack.get();
        int depth=s[0]==null ? 0 : Integer.parseInt(s[0]);
        String event=depth>0 ? s[depth] : "?";
        var perEvent=events.computeIfAbsent(event,k->new ConcurrentHashMap<>());
        Stat stat=perEvent.get(closure);
        if (stat==null) {
            String f="?",fn="?";
            if (closure instanceof LuaClosure c && c.prototype!=null) {
                if (c.prototype.origin!=null) f=c.prototype.origin.file();
                if (c.prototype.name!=null) fn=c.prototype.name;
            }
            stat=new Stat(f,fn);
            var old=perEvent.putIfAbsent(closure,stat);
            if (old!=null) stat=old;
        }
        synchronized (stat) {
            stat.calls++; stat.total+=cost;
            if (cost>stat.max) stat.max=cost;
            if (cost>=SLOW_NS) stat.slow++;
        }
    }

    static synchronized void start() {
        if (started) return;
        started=true;
        try {
            Path dir=Path.of(System.getProperty("user.home"),"Zomboid","SmoothDriveProfiler");
            Files.createDirectories(dir);
            target=dir.resolve("lua-"+System.currentTimeMillis()+".csv");
        } catch (Throwable t) { System.err.println("[SmoothDrive] lua output: "+t); return; }
        Thread t=new Thread(()->{
            while (true) {
                try { Thread.sleep(10000); } catch (InterruptedException e) { return; }
                dump();
            }
        },"SmoothDrive Lua CSV");
        t.setDaemon(true);
        t.start();
        Runtime.getRuntime().addShutdownHook(new Thread(LuaEvents::dump));
        System.out.println("[SmoothDrive] lua event timings: "+target);
    }

    static synchronized void dump() {
        if (target==null) return;
        try (var out=Files.newBufferedWriter(target)) {
            out.write("event,file,function,calls,total_ns,max_ns,slow_calls\n");
            for (var e:events.entrySet())
                for (Stat s:e.getValue().values()) {
                    long calls,total,max,slow;
                    synchronized (s) { calls=s.calls; total=s.total; max=s.max; slow=s.slow; }
                    out.write(e.getKey()+",\""+s.file.replace("\"","'")+"\",\""+s.function.replace("\"","'")+"\","
                        +calls+","+total+","+max+","+slow+"\n");
                }
        } catch (Throwable t) { System.err.println("[SmoothDrive] lua dump: "+t); }
    }

    static byte[] transform(byte[] source) {
        ClassReader reader=new ClassReader(source);
        ClassWriter out=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        int[] counts=new int[2];
        reader.accept(new ClassVisitor(Opcodes.ASM9,out) {
            @Override public MethodVisitor visitMethod(int acc,String name,String desc,String sig,String[] ex) {
                var base=super.visitMethod(acc,name,desc,sig,ex);
                if (!name.equals("trigger") || (acc&Opcodes.ACC_STATIC)!=0) return base;
                return new MethodVisitor(Opcodes.ASM9,base) {
                    @Override public void visitCode() {
                        super.visitCode();
                        mv.visitVarInsn(Opcodes.ALOAD,0);
                        mv.visitFieldInsn(Opcodes.GETFIELD,"zombie/Lua/Event","name","Ljava/lang/String;");
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/LuaEvents","enter","(Ljava/lang/String;)V",false);
                    }
                    @Override public void visitInsn(int op) {
                        if (op>=Opcodes.IRETURN && op<=Opcodes.RETURN) {
                            mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/LuaEvents","leave","()V",false);
                            counts[1]++;
                        }
                        super.visitInsn(op);
                    }
                    @Override public void visitMethodInsn(int op,String owner,String fn,String d,boolean itf) {
                        if (op==Opcodes.INVOKEVIRTUAL && owner.equals("se/krka/kahlua/integration/LuaCaller")
                            && fn.equals("protectedCallVoid")) {
                            counts[0]++;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/LuaEvents","call",
                                "(Lse/krka/kahlua/integration/LuaCaller;Lse/krka/kahlua/vm/KahluaThread;Ljava/lang/Object;[Ljava/lang/Object;)V",false);
                        } else super.visitMethodInsn(op,owner,fn,d,itf);
                    }
                };
            }
        },0);
        System.out.println("[SmoothDrive] lua Event.trigger hooks: call sites="+counts[0]+" returns="+counts[1]);
        return out.toByteArray();
    }
}
