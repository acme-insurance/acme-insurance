package org.acme.sdlc;

import io.smallrye.config.ConfigMapping;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

@ConfigMapping(prefix = "sdlc")
public interface SdlcConfig {

    /** GitHub logins whose human-only labels count. */
    Set<String> maintainers();

    /** GitHub login @mentioned (sdlc.mention) for sdlc:needs-human and sdlc:review-approved. */
    String mention();

    /** isx template each stage instance is branched from. */
    String template();

    Duration stageTimeout();

    Path runLog();
}
