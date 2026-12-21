package smoothdrive;

import java.io.*;
import java.util.concurrent.locks.LockSupport;
import zombie.iso.IsoChunk;

public final class Stages {
    static volatile String[] names={};
    static volatile Stages current;
    static final String HEADER="frame,chunk_index,wx,wy,chunk_ns,site,method,calls,total_ns,max_ns,incomplete,sample";
    final String[] labels=names;
    final Animals animals=new Animals();
    final Loot loot=new Loot();
    final int root=java.util.Arrays.asList(labels).indexOf(Animals.ROOT);
    final long[] total=new long[labels.length], peak=new long[labels.length];
    final int[] calls=new int[labels.length];
    final Thread thread=Thread.currentThread();
    final long frame, started;
    final int index,x,y;
    long duration, since;
    int site=-1, incomplete;
    volatile String sample="";
    Stages(long frame,int index,IsoChunk c) {
        this.frame=frame; this.index=index; x=c.wx; y=c.wy;
        started=System.nanoTime();
    }

    public static void before(int id) {
        Stages s=current;
        if (s==null || s.thread!=Thread.currentThread() || id>=s.labels.length) return;
        // Calls that threw into a local catch block do not have an exit timestamp.
        if (s.site!=-1) { s.incomplete++; if(s.animals.open) s.animals.end(System.nanoTime()); }
        s.site=id;
        s.since=System.nanoTime();
        if(id==s.root) s.animals.begin(s.since);
    }
    public static void after() {
        Stages s=current;
        if (s==null || s.thread!=Thread.currentThread() || s.site<0) return;
        long dt=System.nanoTime()-s.since;
        int i=s.site;
        if(i==s.root) s.animals.end(s.since+dt);
        s.site=-1;
        s.calls[i]++;
        s.total[i]+=dt;
        s.peak[i]=Math.max(s.peak[i],dt);
    }

    // One best-effort stack sample per slow chunk. No stack walks on normal chunks.
    static void watch() {
        while (!Probe.closing) {
            LockSupport.parkNanos(5_000_000);
            Stages s=current;
            if (s==null || !s.sample.isEmpty() || System.nanoTime()-s.started<20_000_000) continue;
            var trace=s.thread.getStackTrace();
            if (current!=s) continue;
            StringBuilder b=new StringBuilder();
            for (var e:trace) {
                if (b.length()>0) b.append(" <- ");
                b.append(e.getClassName()).append('.').append(e.getMethodName());
                if (e.getMethodName().equals("doLoadGridsquare")) break;
            }
            s.sample=b.toString().replace(',',' ');
        }
    }
    void write(BufferedWriter out) throws IOException {
        String prefix=frame+","+index+","+x+","+y+","+duration+",";
        long timed=0;
        for (int i=0;i<labels.length;i++) if (calls[i]>0) {
            timed+=total[i];
            out.write(prefix+i+","+labels[i]+","+calls[i]+","+total[i]+","+peak[i]+",0,");
            out.newLine();
        }
        out.write(prefix+"-1,unattributed,0,"+(duration-timed)+",0,"+incomplete+","+sample);
        out.newLine();
    }
}


