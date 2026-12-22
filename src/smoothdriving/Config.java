package smoothdriving;

import java.nio.file.*;

public final class Config {
    public static volatile boolean animals=true;
    private static boolean loaded;

    public static synchronized void load() {
        if (loaded) return;
        loaded=true;
        try {
            Path dir=Path.of(System.getProperty("user.home"),"Zomboid","SmoothDriving");
            Path file=dir.resolve("config.txt");
            if (!Files.exists(file)) {
                Files.createDirectories(dir);
                Files.writeString(file,"animals=true\n");
            }
            for (String line:Files.readAllLines(file)) {
                int i=line.indexOf('=');
                if (i>0 && line.substring(0,i).trim().equals("animals"))
                    animals=!line.substring(i+1).trim().equalsIgnoreCase("false");
            }
        } catch (Throwable t) { System.err.println("[SmoothDriving] config: "+t); }
        System.out.println("[SmoothDriving] animals="+animals);
    }
}
