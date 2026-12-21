package smoothdrive;
import me.zed_0xff.zombie_buddy.Patch;

@Patch(className="zombie.GameWindow", methodName="logic")
public class Logic {
    @Patch.OnEnter public static void enter() { Probe.enter(0); }
    @Patch.OnExit public static void exit() { Probe.exit(0); }
}
