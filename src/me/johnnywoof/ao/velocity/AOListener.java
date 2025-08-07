package me.johnnywoof.ao.velocity;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.util.Favicon; // for completeness if ever needed
import me.johnnywoof.ao.hybrid.AlwaysOnline;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.net.InetAddress;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public class AOListener {

    private final Pattern usernamePattern = Pattern.compile("^[a-zA-Z0-9_-]{3,16}$");

    private final VelocityLoader loader;
    private final Component motd; // may be null if disabled

    public AOListener(VelocityLoader loader) {
        this.loader = loader;
        String raw = loader.alwaysOnline.config.getProperty("message-motd-offline",
                "&eMojang servers are down,\\n&ebut you can still connect!");
        if ("null".equals(raw)) {
            this.motd = null;
        } else {
            this.motd = LegacyComponentSerializer.legacyAmpersand().deserialize(raw);
        }
    }

    @Subscribe(order = PostOrder.EARLY)
    public void onLogin(LoginEvent event) {
        if (!AlwaysOnline.MOJANG_OFFLINE_MODE) {
            return; // normal auth path
        }

        InboundConnection connection = event.getConnection();
        String username = connection.getUsername();
        if (!validate(username)) {
            event.setResult(LoginEvent.ComponentResult.denied(message(loader.alwaysOnline.config.getProperty(
                    "message-kick-invalid", "Invalid username. Hacking?"))));
            return;
        }

        InetAddress address = connection.getRemoteAddress().getAddress();
        String ip = address.getHostAddress();
        String lastIp = loader.alwaysOnline.database.getIP(username);

        if (lastIp == null) {
            event.setResult(LoginEvent.ComponentResult.denied(message(loader.alwaysOnline.config.getProperty(
                    "message-kick-new", "We can not let you join because the mojang servers are offline!"))));
            loader.getAOInstance().nativeExecutor.log(java.util.logging.Level.INFO,
                    "Denied " + username + " because IP [" + ip + "] has never connected before.");
            return;
        }

        if (!ip.equals(lastIp)) {
            event.setResult(LoginEvent.ComponentResult.denied(message(loader.alwaysOnline.config.getProperty(
                    "message-kick-ip",
                    "We can not let you join since you are not on the same computer you logged on before!"))));
            loader.getAOInstance().nativeExecutor.log(java.util.logging.Level.INFO,
                    "Denied " + username + " because IP mismatch [connected=" + ip + ", last=" + lastIp + "].");
            return;
        }

        // Allow login: Velocity handles online/offline; we cannot force onlineMode per-connection via public API.
        // We simply allow and later adjust profile/permissions if needed.
        // Optionally, we could tag via permissions system here if required.
    }

    @Subscribe(order = PostOrder.LATE)
    public void onProxyPing(ProxyPingEvent event) {
        if (AlwaysOnline.MOJANG_OFFLINE_MODE && this.motd != null) {
            event.setPing(event.getPing().asBuilder().description(this.motd).build());
        }
    }

    @Subscribe
    public void onPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        if (!AlwaysOnline.MOJANG_OFFLINE_MODE) {
            String username = player.getUsername();
            String ip = player.getRemoteAddress().getAddress().getHostAddress();
            UUID uuid = player.getUniqueId();
            // Best-effort async: Velocity scheduler will be used by AlwaysOnline itself for checks;
            // here we update immediately (fast operation) or could be wrapped if needed.
            loader.alwaysOnline.database.updatePlayer(username, ip, uuid);
        }
    }

    private boolean validate(String username) {
        return username != null && usernamePattern.matcher(username).matches();
    }

    private Component message(String msg) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(msg);
    }
}