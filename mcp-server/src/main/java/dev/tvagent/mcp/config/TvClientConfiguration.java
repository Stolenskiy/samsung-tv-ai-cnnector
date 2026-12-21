package dev.tvagent.mcp.config;

import dev.tvagent.tv.RemoteChannel;
import dev.tvagent.tv.StatusProbe;
import dev.tvagent.tv.TokenStore;
import dev.tvagent.tv.WakeOnLan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Wires the plain-Java TV client into Spring. */
@Configuration(proxyBeanMethods = false)
public class TvClientConfiguration {

    /** Opening the remote channel, and a paired TV letting the client in. */
    static final Duration CHANNEL_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    StatusProbe statusProbe(final TvAgentProperties properties) {
        return new StatusProbe(properties.statusTimeout());
    }

    @Bean
    TokenStore tokenStore(final TvAgentHome home) {
        return new TokenStore(home.secretsDir());
    }

    @Bean
    RemoteChannel remoteChannel(final TvAgentProperties properties) {
        return new RemoteChannel(CHANNEL_CONNECT_TIMEOUT, properties.pairingTimeout());
    }

    @Bean
    WakeOnLan wakeOnLan() {
        return new WakeOnLan(WakeOnLan.DEFAULT_PORT);
    }
}
