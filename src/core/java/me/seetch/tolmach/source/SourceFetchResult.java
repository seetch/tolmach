package me.seetch.tolmach.source;

import me.seetch.tolmach.api.LoadResult;

import java.util.Objects;

/**
 * Outcome of fetching a raw language JSON payload from a LanguageSource.
 */
public sealed interface SourceFetchResult
        permits SourceFetchResult.Found, SourceFetchResult.NotFound, SourceFetchResult.Error {

    record Found(byte[] jsonBytes, LoadResult.LoadSource loadSource) implements SourceFetchResult {
        public Found {
            Objects.requireNonNull(jsonBytes, "jsonBytes");
            Objects.requireNonNull(loadSource, "loadSource");
        }
    }

    record NotFound(String detail) implements SourceFetchResult {
        public NotFound {
            Objects.requireNonNull(detail, "detail");
        }
    }

    record Error(LoadResult.FailureReason reason, String detail, Throwable cause) implements SourceFetchResult {
        public Error {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }

        public Error(LoadResult.FailureReason reason, String detail) {
            this(reason, detail, null);
        }
    }
}
