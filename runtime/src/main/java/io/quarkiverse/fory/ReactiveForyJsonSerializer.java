package io.quarkiverse.fory;

import org.jboss.resteasy.reactive.common.types.AllWriteableMarker;

/**
 * RESTEasy Reactive registration of {@link ForyJsonSerializer} carrying {@link AllWriteableMarker},
 * so Quarkus REST resolves it as the single build-time writer for JSON endpoints, instead of
 * keeping a list of candidate writers that get tried in order on every request.
 * <p>
 * The marker narrows only the build-time selection, not the accepted media types. Writer lookup
 * expands structured media type suffixes, so an {@code application/json} writer is also a candidate
 * for vendor subtypes such as {@code application/vnd.example+json}, and writer invocation consults
 * {@code isWriteable} with the actual response media type. {@code isWriteable} therefore stays
 * inherited from {@link ForyJsonSerializer}, which scopes it to the JSON media types the writer
 * actually handles and declines those candidates.
 * <p>
 * The marker interface only exists on the RESTEasy Reactive classpath, so the classic RESTEasy
 * registration keeps using {@link ForyJsonSerializer} directly.
 */
public class ReactiveForyJsonSerializer extends ForyJsonSerializer implements AllWriteableMarker {
}
