package smoothdrive;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.bytebuddy.jar.asm.*;
import zombie.inventory.ItemContainer;

public final class Loot {
    static final int FILL=0, ROLL=1, PROC=2, ADD=3, CONT=4, TYPE=5, MOD=6, CHANCE=7, FIND=8, CHECK=9, N=10;
    static final String[] types={"zombie/inventory/ItemPickerJava","zombie/scripting/ScriptManager",
        "zombie/LoadGridsquarePerformanceWorkaround$ItemPicker"};
    static final String HEADER="frame,chunk_index,wx,wy,kind,seq,type_seq,container_type,items,calls,total_ns,"
        +"roll_calls,roll_ns,proc_calls,proc_ns,add_calls,add_ns,cont_calls,cont_ns,type_calls,type_ns,"
        +"mod_calls,mod_ns,chance_calls,chance_ns,find_calls,find_ns,nested,incomplete";
    static final ConcurrentHashMap<String,AtomicInteger> perType=new ConcurrentHashMap<>();
    static final AtomicLong sequence=new AtomicLong();

    static int index(String name) {
        for (int i=0;i<types.length;i++) if (types[i].equals(name)) return i;
        return -1;
    }
    static int scope(int k,String method) {
        if (k==1) return method.equals("FindItem") ? FIND : -1;
        if (k==2) return method.equals("checkObject") ? CHECK : -1;
        return switch (method) {
            case "fillContainer" -> FILL;
            case "rollItemInternal" -> ROLL;
            case "rollProceduralItemInternal" -> PROC;
            case "tryAddItemToContainer" -> ADD;
            case "rollContainerItemInternal" -> CONT;
            case "getLootType" -> TYPE;
            case "getLootModifier" -> MOD;
            case "getActualSpawnChance" -> CHANCE;
            default -> -1;
        };
    }

    static byte[] transform(int k,byte[] source) {
        ClassReader reader=new ClassReader(source);
        ClassWriter out=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        int[] matches=new int[N];
        reader.accept(new ClassVisitor(Opcodes.ASM9,out) {
            @Override public MethodVisitor visitMethod(int acc,String name,String desc,String sig,String[] exceptions) {
                var base=super.visitMethod(acc,name,desc,sig,exceptions);
                int id=scope(k,name);
                if (id<0 || (acc&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0) return base;
                matches[id]++;
                boolean fill=id==FILL && (acc&Opcodes.ACC_STATIC)!=0 && desc.startsWith("(Lzombie/inventory/ItemContainer;");
                return new MethodVisitor(Opcodes.ASM9,base) {
                    void signal(int value) {
                        mv.visitLdcInsn(value);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/Loot","mark","(I)V",false);
                    }
                    @Override public void visitCode() {
                        super.visitCode();
                        if (fill) {
                            mv.visitVarInsn(Opcodes.ALOAD,0);
                            mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/Loot","begin","(Ljava/lang/Object;)V",false);
                        } else signal(id+1);
                    }
                    @Override public void visitInsn(int op) {
                        if (op>=Opcodes.IRETURN && op<=Opcodes.RETURN) {
                            if (fill) mv.visitMethodInsn(Opcodes.INVOKESTATIC,"smoothdrive/Loot","finish","()V",false);
                            else signal(-id-1);
                        }
                        super.visitInsn(op);
                    }
                };
            }
        },0);
        System.out.println("[SmoothDrive] "+types[k]+" loot hooks fill="+matches[FILL]+" roll="+matches[ROLL]
            +" proc="+matches[PROC]+" add="+matches[ADD]+" cont="+matches[CONT]+" type="+matches[TYPE]
            +" mod="+matches[MOD]+" chance="+matches[CHANCE]+" find="+matches[FIND]+" check="+matches[CHECK]);
        return out.toByteArray();
    }

    record Row(long seq,int order,String type,int items,long total,int[] calls,long[] ns,int nested,int incomplete) {}

    final List<Row> rows=new ArrayList<>();
    final int[] depth=new int[N], calls=new int[N];
    final long[] since=new long[N], ns=new long[N];
    ItemContainer container;
    String type="";
    long seq, fillStart, checkNs;
    int order, fillDepth, nested, checkDepth, checkCalls, brokenChecks;

    static Loot current() {
        Stages s=Stages.current;
        return s==null || s.thread!=Thread.currentThread() ? null : s.loot;
    }

    // Counts every fill in the session so the first call per container type shows up even before driving.
    public static void begin(Object c) {
        String t="?";
        if (c instanceof ItemContainer ic) t=String.valueOf(ic.getType());
        int order=perType.computeIfAbsent(t,x->new AtomicInteger()).incrementAndGet();
        long seq=sequence.incrementAndGet();
        Loot l=current();
        if (l==null) return;
        if (l.fillDepth++>0) { l.nested++; return; }
        Arrays.fill(l.depth,0); Arrays.fill(l.calls,0); Arrays.fill(l.ns,0);
        l.container=c instanceof ItemContainer ic2 ? ic2 : null;
        l.type=t; l.order=order; l.seq=seq; l.nested=0;
        l.fillStart=System.nanoTime();
    }

    public static void finish() {
        Loot l=current();
        if (l==null || l.fillDepth==0 || --l.fillDepth>0) return;
        long total=System.nanoTime()-l.fillStart;
        int broken=0;
        for (int i=1;i<N;i++) if (l.depth[i]!=0) broken++;
        int items=-1;
        try { if (l.container!=null) items=l.container.getItems().size(); } catch (Throwable ignored) {}
        l.rows.add(new Row(l.seq,l.order,l.type,items,total,Arrays.copyOf(l.calls,N),Arrays.copyOf(l.ns,N),l.nested,broken));
        l.container=null;
    }

    public static void mark(int op) {
        Loot l=current();
        if (l==null) return;
        int id=Math.abs(op)-1;
        boolean enter=op>0;
        long now=System.nanoTime();
        if (id==CHECK) {
            if (enter) { if (l.checkDepth++==0) l.checkNs=-now; }
            else if (l.checkDepth>0 && --l.checkDepth==0) { l.checkNs+=now; l.checkCalls++; l.totalCheck+=l.checkNs; }
            return;
        }
        if (l.fillDepth==0 || id<=FILL) return;
        if (enter) { if (l.depth[id]++==0) l.since[id]=now; }
        else if (l.depth[id]>0 && --l.depth[id]==0) { l.calls[id]++; l.ns[id]+=now-l.since[id]; }
    }
    long totalCheck;

    void write(BufferedWriter out,Stages s) throws IOException {
        String prefix=s.frame+","+s.index+","+s.x+","+s.y+",";
        for (Row r:rows) {
            var b=new StringBuilder(prefix).append("fill,").append(r.seq).append(',').append(r.order).append(',')
                .append(r.type.replace(',',' ')).append(',').append(r.items).append(",1,").append(r.total);
            for (int i=1;i<=FIND;i++) b.append(',').append(r.calls[i]).append(',').append(r.ns[i]);
            b.append(',').append(r.nested).append(',').append(r.incomplete);
            out.write(b.toString());
            out.newLine();
        }
        if (checkCalls>0 || !rows.isEmpty()) {
            var b=new StringBuilder(prefix).append("chunk,0,0,,0,").append(checkCalls).append(',').append(totalCheck);
            for (int i=1;i<=FIND;i++) b.append(",0,0");
            b.append(",0,").append(checkDepth+fillDepth);
            out.write(b.toString());
            out.newLine();
        }
    }
}
