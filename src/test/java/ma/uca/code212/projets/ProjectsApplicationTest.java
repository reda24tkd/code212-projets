package ma.uca.code212.projets;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import java.net.URI;
import java.net.http.*;
import java.sql.*;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import static org.junit.jupiter.api.Assertions.*;

/** API HTTP complète : rôles, codes de retour et parcours jusqu'au Product Label. */
class ProjectsApplicationTest {
    static final String SHA="a".repeat(40), DIGEST="sha256:"+"1".repeat(64);
    static TestDatabase database;
    final HttpClient client=HttpClient.newHttpClient();
    String schema;
    HttpServer server;

    @BeforeAll static void database(){database=new TestDatabase();}
    @AfterAll static void close(){if(database!=null)database.close();}
    @BeforeEach void init() throws Exception {
        schema="api_"+UUID.randomUUID().toString().replace("-","");
        var store=new SubmissionStore(database.url,database.user,database.password,schema);
        store.migrate();
        // Chaque rôle a son propre jeton : jeton-TEAM_TOKEN, jeton-CI_TOKEN...
        server=ProjectsApplication.start(store,"127.0.0.1",0,role->"jeton-"+role);
    }
    @AfterEach void cleanup() throws SQLException {
        if(server!=null){server.stop(0);((ExecutorService)server.getExecutor()).shutdownNow();}
        dropSchema();
    }
    void dropSchema() throws SQLException {
        try(Connection c=DriverManager.getConnection(database.url,database.user,database.password);Statement s=c.createStatement()){s.execute("DROP SCHEMA IF EXISTS "+schema+" CASCADE");}
    }
    HttpResponse<String> call(String method,String path,String role,String body) throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+path))
            .method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body));
        if(role!=null)request.header("Authorization","Bearer jeton-"+role);
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    JsonNode expect(int status,HttpResponse<String> response) throws Exception {
        assertEquals(status,response.statusCode(),response.body());
        return new ObjectMapper().readTree(response.body());
    }
    long submit() throws Exception {
        return expect(201,call("POST","/submissions","TEAM_TOKEN","{\"project\":\"alpha\",\"commit\":\""+SHA+"\"}")).get("id").asLong();
    }

    @Test void parcoursCompletJusquAuLabel() throws Exception {
        String root="/submissions/"+submit();
        String build="\"commit\":\""+SHA+"\",\"buildNumber\":\"job#1\"";
        assertEquals("VERIFIED",expect(200,call("POST",root+"/build","CI_TOKEN","{"+build+",\"passed\":true}")).get("status").asText());
        expect(200,call("POST",root+"/attest","CI_TOKEN","{"+build+",\"digest\":\""+DIGEST+"\"}"));
        assertEquals("DEPLOYING",expect(200,call("POST",root+"/approve","REVIEW_TOKEN","{\"digest\":\""+DIGEST+"\"}")).get("status").asText());
        expect(409,call("POST",root+"/label","LABEL_TOKEN","{}"));
        assertEquals("READY",expect(200,call("POST",root+"/recipe","RECIPE_TOKEN","{\"digest\":\""+DIGEST+"\",\"healthy\":true}")).get("status").asText());
        assertTrue(expect(200,call("POST",root+"/label","LABEL_TOKEN","{}")).get("productLabel").asBoolean());
        assertEquals(6,expect(200,call("GET","/events",null,null)).size());
    }
    @Test void chaqueRoleEstSepare() throws Exception {
        String root="/submissions/"+submit();
        expect(403,call("POST","/submissions",null,"{\"project\":\"beta\",\"commit\":\""+SHA+"\"}"));
        expect(403,call("POST",root+"/build","TEAM_TOKEN","{\"commit\":\""+SHA+"\",\"buildNumber\":\"1\",\"passed\":true}"));
        expect(403,call("POST",root+"/approve","CI_TOKEN","{\"digest\":\""+DIGEST+"\"}"));
        expect(403,call("POST",root+"/label","RECIPE_TOKEN","{}"));
        assertEquals("VERIFYING",expect(200,call("GET",root,null,null)).get("status").asText());
    }
    @Test void entreesInvalidesEtRoutesInconnues() throws Exception {
        expect(400,call("POST","/submissions","TEAM_TOKEN","{"));
        expect(400,call("POST","/submissions","TEAM_TOKEN","{\"project\":\"alpha\",\"commit\":\"abc\"}"));
        expect(400,call("GET","/submissions/abc",null,null));
        expect(404,call("GET","/submissions/999",null,null));
        expect(404,call("GET","/submissionsX",null,null));
        expect(404,call("GET","/eventsX",null,null));
        expect(404,call("GET","/healthX",null,null));
        expect(404,call("GET","/metrics/x",null,null));
        expect(405,call("POST","/health",null,"{}"));
        // Caractère nul : refusé par PostgreSQL, erreur du client et non panne.
        expect(400,call("POST","/submissions","TEAM_TOKEN","{\"project\":\"a\\u0000b\",\"commit\":\""+SHA+"\"}"));
        expect(405,call("DELETE","/submissions",null,null));
        expect(405,call("POST","/events",null,"{}"));
    }
    @Test void doublonRefuse() throws Exception {
        submit();
        expect(409,call("POST","/submissions","TEAM_TOKEN","{\"project\":\"alpha\",\"commit\":\""+SHA+"\"}"));
    }
    @Test void panneDuStockageRetourne503() throws Exception {
        assertEquals(200,call("GET","/health",null,null).statusCode());
        dropSchema();
        assertEquals(503,call("GET","/health",null,null).statusCode());
        expect(503,call("GET","/submissions",null,null));
        expect(503,call("GET","/events",null,null));
        assertTrue(call("GET","/metrics",null,null).body().contains("code212_health_seconds_count"));
    }
}
