package dev.tvagent.mcp.tv;

import dev.tvagent.mcp.config.TvAgentProperties;
import dev.tvagent.tv.ChannelResult;
import dev.tvagent.tv.Pairing;
import dev.tvagent.tv.PairingResult;
import dev.tvagent.tv.RemoteChannel;
import dev.tvagent.tv.TokenStore;
import dev.tvagent.tv.TvTarget;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * The only way tools reach a TV's remote channel: pairing stores what the TV granted, and every
 * other use needs that stored pairing (TV-PAIR-R8). Logs say only whether a token exists
 * (TV-TOKEN-R2).
 */
@Component
public class TvChannels {

    /** What a channel tool tells Claude when the TV is not paired (TV-PAIR-R8). */
    public static final String NOT_PAIRED_HINT = "TV Agent is not paired with this TV yet. Call tv_pair first "
            + "(the user accepts a prompt on the TV once), then try again.";

    private static final Logger LOG = LoggerFactory.getLogger(TvChannels.class);

    private final TokenStore store;
    private final RemoteChannel channel;

    public TvChannels(final TokenStore store, final RemoteChannel channel) {
        this.store = store;
        this.channel = channel;
    }

    public static TvTarget targetOf(final TvAgentProperties.Tv tv) {
        return new TvTarget(tv.id(), tv.host(), tv.restPort(), tv.wsPort());
    }

    /** Whether a pairing is stored; reads only the token store (TV-PAIR-R9). */
    // Implements: TV-PAIR-R9
    public boolean isPaired(final TvAgentProperties.Tv tv) {
        return store.load(tv.id()).isPresent();
    }

    /**
     * Pairs with the TV and stores the result before returning it (TV-PAIR-R2). With
     * {@code reset} the stored pairing is ignored, so the TV shows its prompt and any certificate
     * is accepted; the stored pairing is replaced only on success.
     */
    // Implements: TV-PAIR-R2, TV-PAIR-R7
    public PairingResult pair(final TvAgentProperties.Tv tv, final boolean reset) {
        final Optional<Pairing> existing = reset ? Optional.empty() : store.load(tv.id());
        LOG.info("Pairing with TV {} (stored token: {}, reset: {})", tv.id(), existing.isPresent(), reset);
        final PairingResult result = channel.pair(targetOf(tv), existing);
        if (result instanceof PairingResult.Paired paired) {
            store.save(tv.id(), paired.pairing());
        }
        return result;
    }

    /** Opens the channel with the stored pairing; {@code NotPaired} without one, and nothing is sent. */
    // Implements: TV-PAIR-R8
    public ChannelResult open(final TvAgentProperties.Tv tv) {
        final Optional<Pairing> pairing = store.load(tv.id());
        final ChannelResult result = channel.connect(targetOf(tv), pairing);
        if (result instanceof ChannelResult.Connected connected && pairing.isPresent()
                && !connected.pairing().equals(pairing.get())) {
            try {
                store.save(tv.id(), connected.pairing());
            } catch (final RuntimeException e) {
                connected.session().close();
                throw e;
            }
            LOG.info("TV {} renewed its token; stored the new one", tv.id());
        }
        return result;
    }
}
