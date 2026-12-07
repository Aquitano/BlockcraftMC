package me.blockcraft.system.command;

import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.PunishmentType;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.listener.TeamNetworkListener;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Builds every command in the staff and moderation packages, so a new one that only permitted players may run fails here
 * until {@code /team network} has a line for it.
 */
public class StaffCommandDescriptionsTest {

    private static final List<String> PACKAGES = List.of("staff", "moderation");

    /** RankCommand reads LuckPerms as it is built, so it is named here instead of built. */
    private static final String RANK = "rank";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void everyStaffCommandHasALineOnTheTeamNetworkPage() throws Exception {
        var proxy = new FakeProxy();
        var nobody = proxy.join("Nobody");
        var messages = Messages.load(folder.newFolder().toPath(), () -> getClass().getResourceAsStream("/messages.yml"));
        var support = new CommandSupport(new PlayerVisibility(proxy.server), messages);
        Map<Class<?>, Object> known = Map.of(CommandSupport.class, support, Messages.class, messages,
                ProxyServer.class, proxy.server, ZoneId.class, ZoneId.of("UTC"), Duration.class, Duration.ZERO,
                int.class, 0, long.class, 0L, boolean.class, false);

        var staffCommands = new TreeSet<String>();
        staffCommands.add(RANK);
        for (var type : commandClasses()) {
            var constructor = type.getConstructors()[0];
            var arguments = new ArrayList<>();
            for (var parameter : constructor.getParameterTypes()) {
                arguments.add(known.get(parameter));
            }
            var instance = constructor.newInstance(arguments.toArray());
            for (var command : build(type.getMethod("create", typeOfCreate(type)), instance)) {
                if (!command.getNode().canUse(nobody)) {
                    staffCommands.add(command.getNode().getName());
                }
            }
        }

        assertTrue(staffCommands.toString(), staffCommands.containsAll(List.of("strafe", "tempmute", "whois", "goto", "tc")));
        var undescribed = new TreeSet<String>();
        for (String name : staffCommands) {
            if (!messages.has(TeamNetworkListener.DESCRIPTIONS + name)) {
                undescribed.add(name);
            }
        }
        assertEquals(new TreeSet<String>(), undescribed);
    }

    private static Class<?>[] typeOfCreate(Class<?> type) {
        return type.getSimpleName().equals("PunishmentCommands") ? new Class<?>[]{PunishmentType.class} : new Class<?>[0];
    }

    private static List<BrigadierCommand> build(Method create, Object instance) throws Exception {
        var built = new ArrayList<BrigadierCommand>();
        for (var argument : create.getParameterCount() == 0 ? new Object[]{null} : PunishmentType.values()) {
            Object result = argument == null ? create.invoke(instance) : create.invoke(instance, argument);
            if (result instanceof BrigadierCommand command) {
                built.add(command);
            } else if (result instanceof List<?> commands) {
                commands.forEach(command -> built.add((BrigadierCommand) command));
            }
        }
        return built;
    }

    private static List<Class<?>> commandClasses() throws Exception {
        var classes = new ArrayList<Class<?>>();
        var main = Path.of(CommandSupport.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        for (String name : PACKAGES) {
            String packageName = CommandSupport.class.getPackageName() + "." + name;
            try (var files = Files.list(main.resolve(packageName.replace('.', '/')))) {
                for (String file : files.map(path -> path.getFileName().toString())
                        .filter(file -> file.endsWith(".class") && !file.contains("$") && !file.equals("RankCommand.class")).toList()) {
                    var type = Class.forName(packageName + "." + file.replace(".class", ""), false, CommandSupport.class.getClassLoader());
                    if (Stream.of(type.getMethods()).anyMatch(method -> method.getName().equals("create"))) {
                        classes.add(type);
                    }
                }
            }
        }
        return classes;
    }
}
