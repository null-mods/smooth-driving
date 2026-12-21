package smoothdrive;

import java.io.*;
import java.nio.file.*;
import java.lang.management.*;
import java.util.concurrent.*;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoChunk;

public final class Probe {
    private static final ArrayBlockingQueue<Object> rows = new ArrayBlockingQueue<>(4096);
    private static final long[] starts = new long[5], times = new long[5];
    private static volatile Thread owner;
    static volatile boolean disabled, closing;
    private static long frame;
    private static Thread writer;
    private static java.util.List<GarbageCollectorMXBean> collectors;
    private static long start, lastEnd, previousGC, dropped, trip, maxChunk, epoch;
    private static int chunks;
    private static boolean active;

    public static void chunkStart(Object obj) {
        if (disabled || Thread.currentThread()!=owner || !active) return;
        try {
            var s=new Stages(frame,chunks+1,(IsoChunk)obj);
            starts[3]=s.started;
            Stages.current=s;
        } catch (Throwable t) { fail(t); }
    }

    public static void enter(int id) {
        if (disabled) return;
        try {
            if (id >= 0) {
                if (Thread.currentThread()==owner && active) starts[id]=System.nanoTime();
                return;
            }
            owner=Thread.currentThread();
            Stages.current=null;
            frame++;
            active=false;
            IsoPlayer player=IsoPlayer.getInstance();
            if (player==null || !player.isDriving()) { lastEnd=0; return; }
            if (writer==null) init();
            if (lastEnd==0) { trip++; previousGC=gc(); }
            java.util.Arrays.fill(times,0);
            chunks=0;
            maxChunk=0;
            active=true;
            start=System.nanoTime();
        } catch (Throwable t) { fail(t); }
    }

    public static void exit(int id) {
        if (disabled || Thread.currentThread()!=owner || !active) return;
        try {
            long end=System.nanoTime();
            if (id>=0) {
                long cost=end-starts[id];
                times[id]+=cost;
                if (id==3) {
                    Stages s=Stages.current;
                    Stages.current=null;
                    if (s==null) return;
                    s.duration=cost;
                    if (s.site>=0) s.incomplete++;
                    chunks++;
                    maxChunk=Math.max(maxChunk,cost);
                    if (!rows.offer(s)) dropped++;
                }
                return;
            }
            active=false;
            var player=IsoPlayer.getInstance();
            var car=player==null ? null : player.getVehicle();
            if (car==null) { lastEnd=0; return; }
            long totalGC=gc();
            long interval=lastEnd==0 ? -1 : (end-lastEnd)/1000;
            long gap=lastEnd==0 ? -1 : (start-lastEnd)/1000;
            lastEnd=end;
            String row=trip+","+(end-epoch)/1000000+","+car.getCurrentSpeedKmHour()+","+interval+","
                +(end-start)/1000+","+gap+","+times[0]/1000+","+times[1]/1000+","+times[2]/1000+","
                +times[3]/1000+","+times[4]/1000+","+chunks+","+maxChunk/1000+","
                +IsoChunk.loadGridSquare.size()+","+(totalGC-previousGC)+","+dropped+","+frame;
            previousGC=totalGC;
            if (!rows.offer(row)) dropped++;
        } catch (Throwable t) { fail(t); }
    }

    private static long gc() {
        long sum=0;
        for (var bean:collectors) sum+=Math.max(0,bean.getCollectionTime());
        return sum;
    }
    private static void fail(Throwable error) {
        disabled=true;
        System.err.println("[SmoothDrive] disabled: "+error);
    }
    private static void init() {
        collectors=ManagementFactory.getGarbageCollectorMXBeans();
        epoch=System.nanoTime();
        writer=new Thread(Probe::write,"SmoothDrive CSV");
        writer.setDaemon(true);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            closing=true;
            try { writer.join(1800); } catch (InterruptedException ignored) {}
        }));
        writer.start();
        Thread sampler=new Thread(Stages::watch,"SmoothDrive sampler");
        sampler.setDaemon(true);
        sampler.start();
    }
    private static void write() {
        try {
            Path dir=Path.of(System.getProperty("user.home"),"Zomboid","SmoothDriveProfiler");
            Files.createDirectories(dir);
            Path file=dir.resolve("drive-"+System.currentTimeMillis()+".csv");
            Path stages=dir.resolve(file.getFileName().toString().replace("drive-","stages-"));
            try (var out=Files.newBufferedWriter(file,StandardOpenOption.CREATE_NEW);
                 var animals=Files.newBufferedWriter(dir.resolve(file.getFileName().toString().replace("drive-","animals-")),StandardOpenOption.CREATE_NEW);
                 var loot=Files.newBufferedWriter(dir.resolve(file.getFileName().toString().replace("drive-","loot-")),StandardOpenOption.CREATE_NEW);
                 var detail=Files.newBufferedWriter(stages,StandardOpenOption.CREATE_NEW)) {
                animals.write(Animals.HEADER); animals.newLine();
                loot.write(Loot.HEADER); loot.newLine();
                detail.write(Stages.HEADER);
                detail.newLine();
                System.out.println("[SmoothDrive] "+file);
                out.write("trip,elapsed_ms,kmh,interval_us,step_us,gap_us,logic_us,render_us,map_us,chunk_us,position_us,chunks,max_chunk_us,queue_end,gc_ms,dropped,frame");
                out.newLine();
                long flush=0;
                while (!closing || !rows.isEmpty()) {
                    Object row=rows.poll(250,TimeUnit.MILLISECONDS);
                    if (row instanceof Stages s) { s.write(detail); s.animals.write(animals,s); s.loot.write(loot,s); }
                    else if (row instanceof String line) { out.write(line); out.newLine(); }
                    long now=System.nanoTime();
                    if (now-flush>1000000000L) { out.flush(); detail.flush(); animals.flush(); loot.flush(); flush=now; }
                }
            }
        } catch (Throwable t) { fail(t); }
    }
}




