    package smoothdriving;

import java.util.*;
import me.zed_0xff.zombie_buddy.Patch;
import zombie.characters.action.ActionGroup;
import zombie.characters.animals.AnimalDefinitions;
import zombie.core.skinnedmodel.advancedanimation.AnimationSet;

@Patch(className="zombie.gameStates.GameLoadingState", methodName="exit")
public class AnimalPreload {
    @Patch.OnExit
    public static void exit() {
        if (!Config.animals) return;
        long start=System.nanoTime();
        var animal=new LinkedHashSet<String>();
        animal.add("cow");
        try {
            var defs=AnimalDefinitions.getAnimalDefs();
            if (defs!=null) for (var def:defs.values()) if (def!=null && def.animset!=null) animal.add(def.animset);
        } catch (Throwable t) { System.err.println("[SmoothDriving] animal definitions: "+t); }
        var sets=new LinkedHashSet<>(animal);
        sets.add("mannequin");
        int ok=0;
        for (String name:sets) {
            try { AnimationSet.GetAnimationSet(name,false); ok++; }
            catch (Throwable t) { System.err.println("[SmoothDriving] animation set "+name+": "+t); }
        }
        int groups=0;
        for (String name:animal) {
            try { ActionGroup.getActionGroup(name); groups++; }
            catch (Throwable t) { System.err.println("[SmoothDriving] action group "+name+": "+t); }
        }
        System.out.println("[SmoothDriving] preloaded "+ok+" animation sets and "+groups+" action groups "+sets+" in "+(System.nanoTime()-start)/1000000+" ms");
    }
}
