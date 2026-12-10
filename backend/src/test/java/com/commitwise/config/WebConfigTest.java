package com.commitwise.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the comma-separated origin parsing: exact origins,
 * trimming, empty-entry handling, and the absent-variable localhost
 * default.
 */
class WebConfigTest {

    @Test
    void absentConfigurationFallsBackToLocalhost() {
        assertThat(new WebConfig(null).parseOrigins())
                .containsExactly("http://localhost:3000");
        assertThat(new WebConfig("").parseOrigins())
                .containsExactly("http://localhost:3000");
        assertThat(new WebConfig("   ").parseOrigins())
                .containsExactly("http://localhost:3000");
    }

    @Test
    void splitsTrimsAndDropsEmptyEntries() {
        assertThat(new WebConfig(" https://a.vercel.app ,https://b.vercel.app,, ,").parseOrigins())
                .containsExactly("https://a.vercel.app", "https://b.vercel.app");
    }

    @Test
    void singleOriginWithoutComma() {
        assertThat(new WebConfig("https://commitwise.vercel.app").parseOrigins())
                .containsExactly("https://commitwise.vercel.app");
    }

    @Test
    void allEmptyEntriesFallBackToLocalhost() {
        assertThat(new WebConfig(" ,, , ").parseOrigins())
                .containsExactly("http://localhost:3000");
    }
}
