package smoothdrive;

import java.io.*;
import net.bytebuddy.jar.asm.*;

public final class Animals {
    static final String[] types={"zombie/characters/animals/IsoAnimal",
        "zombie/core/skinnedmodel/advancedanimation/AnimationSet","zombie/util/PZXmlUtil"};
    static final String[] methods={"<init>","Load","parseXmlInternal"};
    static final String ROOT="zombie.characters.animals.AnimalPopulationManager.addChunkToWorld";
    static final String HEADER="frame,chunk_index,wx,wy,population_ns,constructors,constructor_only_ns,loads,load_in_ctor_ns,load_outside_ctor_ns,other_ns,xml_calls,xml_in_load_ns,incomplete";
    static int index(String name) {
        for(int i=0;i<types.length;i++) if(types[i].equals(name)) return i;
        return -1;
    }
    static byte[] transform(int k,byte[] source) {
        ClassReader reader=new ClassReader(source);
        ClassWriter out=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        int[] matches={0};
        reader.accept(new ClassVisitor(Opcodes.ASM9,out) {
            @Override public MethodVisitor visitMethod(int acc,String name,String desc,String sig,String[] exceptions) {
                var base=super.visitMethod(acc,name,desc,sig,exceptions);
                if(!methods[k].equals(name)) return base;
                matches[0]++;
                return new MethodVisitor(Opcodes.ASM9,base) {
                    void signal(int value) {
                        mv.visitLdcInsn(value);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/Animals","mark","(I)V",false);
                    }
                    @Override public void visitCode() {
                        super.visitCode();
                        // Don't access uninitialized this. Include the superclass constructor.
                        signal(k+1);
                    }
                    @Override public void visitInsn(int op) {
                        if(op>=Opcodes.IRETURN && op<=Opcodes.RETURN) signal(-k-1);
                        super.visitInsn(op);
                    }
                };
            }
        },0);
        System.out.println("[SmoothDrive] "+types[k]+"."+methods[k]+" hooks="+matches[0]);
        return out.toByteArray();
    }

    // Partition elapsed time by active scopes, collapsing constructor delegation.
    int ctor,load,xml,constructors,loads,xmlCalls,errors;
    long last,creation,animation,external,parsing;
    boolean open;
    void begin(long t) { open=true; last=t; }
    void tick(long now) {
        long delta=now-last;
        last=now;
        if(load>0) {
            if(ctor>0) animation+=delta; else external+=delta;
            if(xml>0) parsing+=delta;
        } else if(ctor>0) creation+=delta;
    }
    public static void mark(int op) {
        Stages s=Stages.current;
        if(s==null || s.thread!=Thread.currentThread()) return;
        Animals a=s.animals;
        if(!a.open) return;
        a.tick(System.nanoTime());
        switch(op) {
            case 1 -> { if(a.ctor++==0) a.constructors++; }
            case 2 -> { if(a.load++==0) a.loads++; }
            case 3 -> { if(a.xml++==0 && a.load>0) a.xmlCalls++; }
            case -1 -> a.ctor--;
            case -2 -> a.load--;
            case -3 -> a.xml--;
        }
    }
    void end(long now) {
        tick(now);
        if(ctor!=0 || load!=0 || xml!=0) errors++;
        ctor=load=xml=0;
        open=false;
    }
    void write(BufferedWriter out,Stages s) throws IOException {
        if(s.root<0 || s.calls[s.root]==0) return;
        long total=s.total[s.root],other=total-creation-animation-external;
        out.write(s.frame+","+s.index+","+s.x+","+s.y+","+total+","+constructors+","+creation+
            ","+loads+","+animation+","+external+","+other+","+xmlCalls+","+parsing+","+errors);
        out.newLine();
    }
}
