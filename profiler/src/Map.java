package smoothdrive;
import me.zed_0xff.zombie_buddy.Patch;

@Patch(className="zombie.iso.IsoChunkMap", methodName="updateInternal")
public class Map {
    @Patch.OnEnter public static void enter() { Probe.enter(2); }
    @Patch.OnExit public static void exit() { Probe.exit(2); }
}
