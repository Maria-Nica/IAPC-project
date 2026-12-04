package com.edupulse.retrievalpost.stitch;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Neighbor stitching settings, bound from "app.stitch".
 *
 * @param radius      how many chunks before and after each retrieved chunk are added
 * @param tokenBudget maximum number of tokens of all passages sent to the model
 */
@ConfigurationProperties(prefix = "app.stitch")
public record StitchProperties(int radius, int tokenBudget) {

    public StitchProperties {
        radius = radius < 0 ? 1 : radius;
        tokenBudget = tokenBudget <= 0 ? 6000 : tokenBudget;
    }
}
