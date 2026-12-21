package smoothdrive;
import me.zed_0xff.zombie_buddy.Patch;

@Patch(className="zombie.iso.IsoChunk", methodName="doLoadGridsquare")
public class Chunk {
    @Patch.OnEnter public static void enter(@Patch.This Object chunk) { Probe.chunkStart(chunk); }
    @Patch.OnExit public static void exit() { Probe.exit(3); }
}
