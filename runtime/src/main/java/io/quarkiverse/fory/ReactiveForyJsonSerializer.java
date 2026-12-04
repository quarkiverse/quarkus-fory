package io.quarkiverse.fory;

import java.lang.annotation.Annotation;
import java.lang.reflect.Type;

import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.common.types.AllWriteableMarker;

/**
 * RESTEasy Reactive registration of {@link ForyJsonSerializer} carrying {@link AllWriteableMarker},
 * so Quarkus REST resolves it as the single build-time writer for JSON endpoints, instead of
 * keeping a list of candidate writers that get tried in order on every request.
 * <p>
 * The marker interface only exists on the RESTEasy Reactive classpath, so the classic RESTEasy
 * registration keeps using {@link ForyJsonSerializer} directly.
 */
public class ReactiveForyJsonSerializer extends ForyJsonSerializer implements AllWriteableMarker {

    /**
     * The provider is only a candidate for {@code application/json} endpoints (see the
     * {@code @Produces} annotation and the build-time registration), and Fory JSON can write any
     * object, so it can accept every candidate.
     */
    @Override
    public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
        return true;
    }
}
