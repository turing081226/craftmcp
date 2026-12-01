package local.craftmcp.presentation;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Shows a slide deck on a 16 x 9 map-art screen inside a generated auditorium.
 *
 * <p>{@code /present start} gathers players in the auditorium; slides are PNG files in
 * {@code plugins/PresentationHall/slides/}, shown in file-name order.
 */
public final class PresentationHallPlugin extends JavaPlugin {
    private SlideDeck deck;
    private Hall hall;
    private Presentation presentation;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        File slides = new File(getDataFolder(), "slides");
        if (!slides.isDirectory()) copyBundledSlides(slides);

        deck = new SlideDeck(this, slides);
        hall = new Hall(this);
        presentation = new Presentation(this, deck, hall);
        deck.reload(() -> getLogger().info("Slides ready: " + deck.size() + " (" + slides.getPath() + ")"));
        hall.loadIfBuilt(presentation);

        PresentCommand command = new PresentCommand(this, presentation, hall, deck);
        PluginCommand present = Objects.requireNonNull(getCommand("present"));
        present.setExecutor(command);
        present.setTabCompleter(command);
        getServer().getPluginManager().registerEvents(new HallListener(presentation, hall), this);
    }

    @Override
    public void onDisable() {
        if (presentation != null) presentation.end(null);
    }

    /** Copies slide-01.png, slide-02.png, ... from the plugin jar until one is missing. */
    private void copyBundledSlides(File target) {
        if (!target.mkdirs() && !target.isDirectory()) {
            getLogger().warning("Cannot create " + target);
            return;
        }
        int copied = 0;
        for (int i = 1; i < 100; i++) {
            String name = String.format("slide-%02d.png", i);
            try (InputStream in = getResource("slides/" + name)) {
                if (in == null) break;
                Files.copy(in, new File(target, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
                copied++;
            } catch (IOException e) {
                getLogger().warning("Cannot copy bundled slide " + name + ": " + e.getMessage());
            }
        }
        getLogger().info("Copied " + copied + " bundled slides to " + target.getPath());
    }
}
