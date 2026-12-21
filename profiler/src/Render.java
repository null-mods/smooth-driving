package smoothdrive;
import me.zed_0xff.zombie_buddy.Patch;

@Patch(className="zombie.GameWindow", methodName="renderInternal")
public class Render {
    @Patch.OnEnter public static void enter() { Probe.enter(1); }
    @Patch.OnExit public static void exit() { Probe.exit(1); }
}
