package io.quarkiverse.fory.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import jakarta.ws.rs.RuntimeType;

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
 * the client writer stays {@link ForyJsonSerializer}, whose {@code isWriteable} stays scoped to
 * JSON media types.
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
