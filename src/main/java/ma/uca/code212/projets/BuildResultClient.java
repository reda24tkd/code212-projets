package ma.uca.code212.projets;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import com.fasterxml.jackson.databind.*;
public final class BuildResultClient {
    public record BuildResult(String commit,String buildNumber,boolean passed) {}
    private final URI base;
    public BuildResultClient(URI base){this.base=base;}
    public BuildResult fetch() throws Exception {
        HttpRequest req=HttpRequest.newBuilder(base.resolve("/build-result")).timeout(Duration.ofSeconds(5)).GET().build();
        var response=HttpClient.newHttpClient().send(req,HttpResponse.BodyHandlers.ofString());
        if(response.statusCode()!=200)throw new IllegalStateException("GET résultat : "+response.statusCode());
        JsonNode json=new ObjectMapper().readTree(response.body());
        if(!json.path("commit").isTextual()||!json.path("commit").asText().matches("[0-9a-f]{40}")||
           !json.path("buildNumber").isTextual()||json.path("buildNumber").asText().isBlank()||!json.path("passed").isBoolean())
            throw new IllegalArgumentException("contrat de résultat invalide");
        return new BuildResult(json.get("commit").asText(),json.get("buildNumber").asText(),json.get("passed").asBoolean());
    }
}
