package ma.uca.code212.projets;

import au.com.dius.pact.provider.junit5.*;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

@Provider("build-result-provider")
@PactFolder("target/pacts")
class BuildResultProviderIT {
    HttpServer server;
    @BeforeEach void start(PactVerificationContext context)throws Exception{
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/build-result", x->{
            try(x){
                String body="{\"commit\":\""+"a".repeat(40)+"\",\"buildNumber\":\"42\",\"passed\":true}";
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                x.getResponseHeaders().set("Content-Type","application/json");
                x.sendResponseHeaders(200,bytes.length);x.getResponseBody().write(bytes);
            }
        });
        server.start();context.setTarget(new HttpTestTarget("127.0.0.1",server.getAddress().getPort()));
    }
    @TestTemplate @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context){context.verifyInteraction();}
    @AfterEach void stop(){if(server!=null)server.stop(0);}
}
