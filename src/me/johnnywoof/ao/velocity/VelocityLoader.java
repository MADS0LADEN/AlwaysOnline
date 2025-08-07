package me.johnnywoof.ao.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import me.johnnywoof.ao.NativeExecutor;
import me.johnnywoof.ao.hybrid.AlwaysOnline;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

@Plugin(id = "alwaysonline", name = "AlwaysOnline", version = "6.1")
public class VelocityLoader implements NativeExecutor {

    private final ProxyServer proxyServer;
    private final Logger logger;
    private final Path dataDirectory;

    public final AlwaysOnline alwaysOnline = new AlwaysOnline(this);

    private final Map<Integer, ScheduledTask> taskIdToTask = new ConcurrentHashMap<>();
    private final AtomicInteger taskIdSequence = new AtomicInteger(1);

    @Inject
    public VelocityLoader(ProxyServer proxyServer, Logger logger, @com.velocitypowered.api.plugin.annotation.DataDirectory Path dataDirectory) {
        this.proxyServer = proxyServer;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        this.alwaysOnline.reload();
        this.registerListener();
        this.registerCommands();
    }

    private void registerCommands() {
        CommandManager commandManager = this.proxyServer.getCommandManager();

        SimpleCommand command = new SimpleCommand() {
            @Override
            public void execute(Invocation invocation) {
                String[] args = invocation.arguments();
                if (args.length != 1) {
                    VelocityLoader.this.displayHelp(invocation);
                    return;
                }

                String sub = args[0].toLowerCase();
                String pluginName = "AlwaysOnline";

                switch (sub) {
                    case "toggle":
                        AlwaysOnline.MOJANG_OFFLINE_MODE = !AlwaysOnline.MOJANG_OFFLINE_MODE;
                        invocation.source().sendMessage(legacy("&6Mojang offline mode is now " + (AlwaysOnline.MOJANG_OFFLINE_MODE ? "&aenabled" : "&cdisabled") + "&6!"));
                        if (!AlwaysOnline.MOJANG_OFFLINE_MODE) {
                            invocation.source().sendMessage(legacy("&6" + pluginName + " will now treat the mojang servers as being online."));
                        } else {
                            invocation.source().sendMessage(legacy("&6" + pluginName + " will no longer treat the mojang servers as being online."));
                        }
                        break;
                    case "disable":
                        AlwaysOnline.CHECK_SESSION_STATUS = false;
                        invocation.source().sendMessage(legacy("&6" + pluginName + " has been disabled! " + pluginName + " will no longer check to see if the session server is offline."));
                        break;
                    case "enable":
                        AlwaysOnline.CHECK_SESSION_STATUS = true;
                        invocation.source().sendMessage(legacy("&6" + pluginName + " has been enabled! " + pluginName + " will now check to see if the session server is offline."));
                        break;
                    case "reload":
                        VelocityLoader.this.alwaysOnline.reload();
                        invocation.source().sendMessage(legacy("&6Configuration reloaded."));
                        break;
                    case "debug":
                        VelocityLoader.this.alwaysOnline.printDebugInformation();
                        invocation.source().sendMessage(legacy("&aCheck console for debug information"));
                        break;
                    case "resetcache":
                        VelocityLoader.this.alwaysOnline.database.resetCache();
                        VelocityLoader.this.logger.info("Cache reset'd");
                        invocation.source().sendMessage(legacy("&aCache has been reset."));
                        break;
                    default:
                        VelocityLoader.this.displayHelp(invocation);
                        break;
                }

                VelocityLoader.this.alwaysOnline.saveState();
            }
        };

        commandManager.register(commandManager.metaBuilder("alwaysonline").aliases("ao").build(), command);
    }

    private void displayHelp(SimpleCommand.Invocation invocation) {
        invocation.source().sendMessage(legacy("&6&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;[&2AlwaysOnline &7" + "6.1" + "&6]&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;&mdash;"));
        invocation.source().sendMessage(legacy("&6/alwaysonline toggle - &2Toggles between mojang online mode"));
        invocation.source().sendMessage(legacy("&6/alwaysonline enable - &2Enables the plugin"));
        invocation.source().sendMessage(legacy("&6/alwaysonline disable - &2Disables the plugin"));
    }

    private Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    @Override
    public int runAsyncRepeating(Runnable runnable, long delay, long period, TimeUnit timeUnit) {
        long delayMillis = timeUnit.toMillis(delay);
        long periodMillis = timeUnit.toMillis(period);

        ScheduledTask task = this.proxyServer.getScheduler()
                .buildTask(this, runnable)
                .delay(Duration.ofMillis(delayMillis))
                .repeat(Duration.ofMillis(periodMillis))
                .schedule();

        int id = this.taskIdSequence.getAndIncrement();
        this.taskIdToTask.put(id, task);
        return id;
    }

    @Override
    public void cancelTask(int taskID) {
        ScheduledTask task = this.taskIdToTask.remove(taskID);
        if (task != null) {
            task.cancel();
        }
    }

    @Override
    public void cancelAllOurTasks() {
        for (Map.Entry<Integer, ScheduledTask> e : this.taskIdToTask.entrySet()) {
            e.getValue().cancel();
        }
        this.taskIdToTask.clear();
    }

    @Override
    public void unregisterAllListeners() {
        this.proxyServer.getEventManager().unregisterListeners(this);
    }

    @Override
    public void log(Level level, String message) {
        this.logger.log(level, message);
    }

    @Override
    public Path dataFolder() {
        return this.dataDirectory;
    }

    @Override
    public void disablePlugin() {
        // Not supported by Velocity's public API; best-effort no-op.
        this.logger.warning("Disable requested, but Velocity does not support disabling plugins at runtime.");
    }

    @Override
    public void registerListener() {
        this.proxyServer.getEventManager().register(this, new AOListener(this));
    }

    @Override
    public void broadcastMessage(String message) {
        Component component = LegacyComponentSerializer.legacyAmpersand().deserialize(message);
        this.proxyServer.getAllPlayers().forEach(p -> p.sendMessage(component));
    }

    @Override
    public AlwaysOnline getAOInstance() {
        return this.alwaysOnline;
    }
}