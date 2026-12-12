package dev.zyzy.jev.network;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.zyzy.jev.ai.*;
import java.net.*;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JevSuccessionHttpClientTest {
    @Test void ordinaryInvitationAndFreshOnsiteAcceptanceHaveSeparateCompleteMenus() throws Exception {
        var sent=new AtomicReference<String>();var stage=new AtomicReference<>(false);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",e->{sent.set(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            String selected=stage.get()?"ACCEPT_LEADERSHIP":"GO_PUBLIC_POINT";
            var bytes=("{\"model\":\"jev-1.13.0\",\"answers\":{\"action\":{\"type\":\"choice\",\"choice\":\""+selected+"\",\"confidence\":0.2,\"probabilities\":{\""+selected+"\":0.6,\"DECLINE_LEADERSHIP\":0.2,\"IDLE\":0.2}}},\"usage\":{\"input_tokens\":7,\"output_tokens\":2}}").getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(200,bytes.length);try(var out=e.getResponseBody()){out.write(bytes);}});server.start();
        try(var client=new JevHttpClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"local",JevHttpClient.MODEL,Duration.ofSeconds(2))){
            for(boolean onsite:List.of(false,true)){
                stage.set(onsite);var observation=new VillagerSuccessionObservation(UUID.randomUUID(),100,Map.of("source","public-city-succession","nominationId",UUID.randomUUID().toString()),onsite,true,8,20,true);
                var answer=client.evaluate((VillagerSnapshot)observation).get(3,TimeUnit.SECONDS);
                assertEquals(onsite?"ACCEPT_LEADERSHIP":"GO_PUBLIC_POINT",answer.action().name());
                var root=JsonParser.parseString(sent.get()).getAsJsonObject();var criteria=root.getAsJsonObject("questions").getAsJsonObject("action").getAsJsonObject("criteria");
                assertEquals(onsite?Set.of("ACCEPT_LEADERSHIP","DECLINE_LEADERSHIP","IDLE"):Set.of("GO_PUBLIC_POINT","DECLINE_LEADERSHIP","IDLE"),criteria.keySet());
                assertEquals(onsite,root.getAsJsonObject("state").get("onsiteReading").getAsBoolean());
                assertTrue(root.getAsJsonObject("questions").getAsJsonObject("action").get("instructions").getAsString().contains("not acceptance"));
            }
        }finally{server.stop(0);}
    }
}
