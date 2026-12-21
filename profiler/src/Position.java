package smoothdrive;
import me.zed_0xff.zombie_buddy.Patch;

@Patch(className="zombie.iso.IsoChunkMap", methodName="ProcessChunkPos")
public class Position {
    @Patch.OnEnter public static void enter() { Probe.enter(4); }
    @Patch.OnExit public static void exit() { Probe.exit(4); }
}
