package dev.zyzy.jev.village;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeepSeekSuccessionClientTest {
    @Test void institutionalHttpKeepsAll128CandidatesAndCanNominateTheLastWithoutClaimingConsent() throws Exception {
        var sent=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",e->{sent.set(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            var bytes=("{\"model\":\"local\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"action\\\":\\\"NOMINATE\\\",\\\"candidate\\\":\\\"n127\\\",\\\"reason\\\":\\\"Invite this member\\\"}\"}}],\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":4}}").getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(200,bytes.length);try(var out=e.getResponseBody()){out.write(bytes);}});
        server.start();
        try {
            var snapshot=new SuccessionSnapshot(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1,1,100,
                    java.util.stream.IntStream.range(0,128).mapToObj(i->"n"+i).toList(),List.of());
            var answer=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local").decideSuccession(snapshot).get(3,TimeUnit.SECONDS);
            assertEquals(127,answer.candidate());assertFalse(answer.waiting());
            var messages=JsonParser.parseString(sent.get()).getAsJsonObject().getAsJsonArray("messages");
            var facts=JsonParser.parseString(messages.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            assertEquals(128,facts.getAsJsonArray("candidates").size());
            assertEquals("n127",facts.getAsJsonArray("candidates").get(127).getAsString());
            assertTrue(messages.get(0).getAsJsonObject().get("content").getAsString().contains("not consent"));
            assertTrue(sent.get().getBytes(StandardCharsets.UTF_8).length<=32768);
        } finally { server.stop(0); }
    }
    @Test void missingProviderUsageIsUnknownFailureRatherThanInventedZeroUsage() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",e->{e.getRequestBody().readAllBytes();var bytes="{\"model\":\"local\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"action\\\":\\\"WAIT\\\",\\\"reason\\\":\\\"Consider later\\\"}\"}}]}".getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(200,bytes.length);try(var out=e.getResponseBody()){out.write(bytes);}});server.start();
        try {
            var client=new DeepSeekChiefClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local");
            var snapshot=new SuccessionSnapshot(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1,1,100,List.of("n0"),List.of());
            assertThrows(java.util.concurrent.ExecutionException.class,()->client.decideSuccession(snapshot).get(3,TimeUnit.SECONDS));
        }finally{server.stop(0);}
    }
}
