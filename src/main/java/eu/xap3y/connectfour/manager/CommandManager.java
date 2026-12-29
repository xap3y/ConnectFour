package eu.xap3y.connectfour.manager;

import eu.xap3y.connectfour.ConnectFour;
import eu.xap3y.connectfour.util.Utils;
import org.bukkit.command.CommandSender;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.annotations.AnnotationParser;
import org.incendo.cloud.bukkit.BukkitCommandManager;
import org.incendo.cloud.bukkit.CloudBukkitCapabilities;
import org.incendo.cloud.bukkit.parser.OfflinePlayerParser;
import org.incendo.cloud.bukkit.parser.PlayerParser;
import org.incendo.cloud.caption.CaptionVariable;
import org.incendo.cloud.exception.ArgumentParseException;
import org.incendo.cloud.exception.InvalidSyntaxException;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.exception.parsing.ParserException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.LegacyPaperCommandManager;
import org.jetbrains.annotations.NotNull;

public class CommandManager {

    private static AnnotationParser<CommandSender> parser;

    public CommandManager() {
        parser = createParser();
    }

    public void parse(@NotNull Object... instances) {
        parser.parse(instances);
    }

    private BukkitCommandManager<CommandSender> createCommandManager() {
        ExecutionCoordinator<CommandSender> coordinator = ExecutionCoordinator.asyncCoordinator();
        LegacyPaperCommandManager<CommandSender> manager = new LegacyPaperCommandManager<CommandSender>(
                ConnectFour.getInstance(),
                coordinator,
                SenderMapper.identity()
        );
        if (manager.hasCapability(CloudBukkitCapabilities.NATIVE_BRIGADIER)) {
            manager.registerBrigadier();
            manager.brigadierManager().setNativeNumberSuggestions(false);
        }
        translateErrors(manager);
        return manager;
    }

    private static void translateErrors(BukkitCommandManager<CommandSender> manager) {
        manager.exceptionController()
                .registerHandler(InvalidSyntaxException.class, c -> respond(c.context().sender(), "wrong_usage",
                        "usage", "/" + LangManager.usage(c.exception().correctSyntax())))
                .registerHandler(NoPermissionException.class, c -> respond(c.context().sender(), "no_permission"))
                .registerHandler(ArgumentParseException.class, c -> {
                    Throwable cause = c.exception().getCause();
                    boolean player = cause instanceof PlayerParser.PlayerParseException || cause instanceof OfflinePlayerParser.OfflinePlayerParseException;
                    String input = "";
                    if (cause instanceof ParserException) {
                        for (CaptionVariable variable : ((ParserException) cause).captionVariables()) {
                            if (variable.key().equals("input")) input = variable.value();
                        }
                    }
                    respond(c.context().sender(), player ? "player_not_found" : "invalid_argument", "input", input);
                });
    }

    private static void respond(CommandSender sender, String path, String... placeholders) {
        ConnectFour.getTexter().response(sender, LangManager.getStringPrefixed(path, Utils.mapOf(placeholders)), true, false);
    }

    private AnnotationParser<CommandSender> createParser() {
        return new AnnotationParser<>(createCommandManager(), CommandSender.class);
    }
}

