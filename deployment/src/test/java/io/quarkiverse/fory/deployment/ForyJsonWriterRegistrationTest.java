package io.quarkiverse.fory.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import jakarta.ws.rs.RuntimeType;
import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;

import io.quarkiverse.fory.ForyJsonSerializer;
import io.quarkiverse.fory.ReactiveForyJsonSerializer;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.resteasy.reactive.spi.MessageBodyReaderBuildItem;
import io.quarkus.resteasy.reactive.spi.MessageBodyWriterBuildItem;

/**
 * The JSON writer registration in {@code registerJsonHandler} is shared between the server and the
 * client runtime types. Only the server writer may carry {@code AllWriteableMarker} (via
 * {@link ReactiveForyJsonSerializer}) so Quarkus REST resolves it as the single build-time writer;
 * the client writer stays {@link ForyJsonSerializer}.
 * <p>
 * The marker narrows only the build-time selection, not the accepted media types: writer lookup
 * expands structured media type suffixes, so an {@code application/json} writer is also a candidate
 * for vendor subtypes such as {@code application/vnd.example+json}. Both writers must therefore
 * keep {@code isWriteable} scoped to the JSON media types they actually handle, declining those
 * candidates at request time instead of claiming every entity.
 */
public class ForyJsonWriterRegistrationTest {

    @Test
    public void serverWriterIsReactiveForyJsonSerializer() throws Exception {
        assertEquals(ReactiveForyJsonSerializer.class.getName(),
                jsonWriterClassNameFor(RuntimeType.SERVER));
    }

    @Test
    public void clientWriterStaysForyJsonSerializer() throws Exception {
        assertEquals(ForyJsonSerializer.class.getName(),
                jsonWriterClassNameFor(RuntimeType.CLIENT));
    }

    /**
     * Writer selection consults {@code isWriteable} with the actual response media type, so both the
     * reactive (server) and the plain (client) writer must accept only what they handle and decline
     * the vendor JSON candidates that suffix expansion hands them.
     */
    @Test
    public void jsonWritersGateOnHandledMediaTypes() {
        assertWriteableGate(new ReactiveForyJsonSerializer(), "reactive");
        assertWriteableGate(new ForyJsonSerializer(), "plain");
    }

    private static void assertWriteableGate(ForyJsonSerializer serializer, String label) {
        Class<?> type = Object.class;
        Annotation[] annotations = new Annotation[0];
        assertTrue(serializer.isWriteable(type, type, annotations, MediaType.valueOf("application/json")),
                label + " writer must keep handling application/json");
        assertFalse(serializer.isWriteable(type, type, annotations, MediaType.valueOf("application/vnd.example+json")),
                label + " writer must decline vendor JSON subtypes reached through suffix expansion");
        assertFalse(serializer.isWriteable(type, type, annotations, MediaType.valueOf("text/plain")),
                label + " writer must decline non-JSON media types");
        assertFalse(serializer.isWriteable(type, type, annotations, null),
                label + " writer must decline a missing media type");
    }

    private static String jsonWriterClassNameFor(RuntimeType runtimeType) throws Exception {
        List<MessageBodyWriterBuildItem> writers = new ArrayList<>();
        Method registerJsonHandler = ForyProcessor.class.getDeclaredMethod("registerJsonHandler",
                RuntimeType.class, BuildProducer.class, BuildProducer.class);
        registerJsonHandler.setAccessible(true);
        registerJsonHandler.invoke(new ForyProcessor(), runtimeType,
                (BuildProducer<MessageBodyReaderBuildItem>) item -> {
                },
                (BuildProducer<MessageBodyWriterBuildItem>) writers::add);
        assertEquals(1, writers.size(), "expected exactly one JSON writer build item");
        return writers.get(0).getClassName();
    }
}
