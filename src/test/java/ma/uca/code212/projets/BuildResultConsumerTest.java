package ma.uca.code212.projets;
import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.annotations.Pact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.net.URI;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName="build-result-provider", pactVersion=PactSpecVersion.V3)
class BuildResultConsumerTest {
    @Pact(consumer="code212-projets",provider="build-result-provider")
    public RequestResponsePact result(PactDslWithProvider builder){
        return builder.uponReceiving("résultat de vérification")
            .path("/build-result").method("GET")
            .willRespondWith().status(200).headers(Map.of("Content-Type","application/json"))
            .body(new PactDslJsonBody().stringMatcher("commit","[0-9a-f]{40}","a".repeat(40))
                .stringType("buildNumber","42").booleanType("passed",true)).toPact();
    }
    @Test @PactTestFor(pactMethod="result", pactVersion=PactSpecVersion.V3)
    void consommeLeResultat(MockServer server)throws Exception{
        var result=new BuildResultClient(URI.create(server.getUrl())).fetch();
        assertEquals("a".repeat(40),result.commit());assertEquals("42",result.buildNumber());assertTrue(result.passed());
    }
}
