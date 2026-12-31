package ma.uca.code212.projets;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.UnaryOperator;

public final class ProjectsApplication {
    static final ObjectMapper JSON=new ObjectMapper();
    static final double[] BOUNDS={0.005,0.01,0.025,0.05,0.1,0.2,0.5,1,2,5};
    static final LongAdder[] BUCKETS=new LongAdder[BOUNDS.length];
    static final LongAdder COUNT=new LongAdder(), NANOS=new LongAdder();
    static { Arrays.setAll(BUCKETS,i->new LongAdder()); }
    static void observe(long nanos){
        COUNT.increment(); NANOS.add(nanos);
        for(int i=0;i<BOUNDS.length;i++)if(nanos/1e9<=BOUNDS[i])BUCKETS[i].increment();
    }
    static String metrics(){
        StringBuilder b=new StringBuilder("# TYPE code212_health_seconds histogram\n");
        for(int i=0;i<BOUNDS.length;i++)b.append("code212_health_seconds_bucket{le=\"").append(BOUNDS[i]).append("\"} ").append(BUCKETS[i].sum()).append("\n");
        return b.append("code212_health_seconds_bucket{le=\"+Inf\"} ").append(COUNT.sum()).append("\ncode212_health_seconds_count ").append(COUNT.sum()).append("\ncode212_health_seconds_sum ").append(NANOS.sum()/1e9).append("\n").toString();
    }
    static String env(String key,String fallback){ return System.getenv().getOrDefault(key,fallback); }
    public static void main(String[] args) throws Exception {
        int port=args.length==0?Integer.parseInt(env("PORT","8080")):Integer.parseInt(args[0]);
        SubmissionStore store=new SubmissionStore(env("DB_URL","jdbc:postgresql://localhost:5432/code212"),env("DB_USER","code212"),env("DB_PASSWORD",""),env("DB_SCHEMA","public"));
        store.migrate();
        start(store,env("BIND_ADDRESS","127.0.0.1"),port,System::getenv);
        System.out.println("Code212 Projets : port "+port);
    }
    /** Démarre l'API ; tokens fournit le jeton attendu pour chaque rôle, le port 0 choisit un port libre. */
    static HttpServer start(SubmissionStore store,String bind,int port,UnaryOperator<String> tokens) throws java.io.IOException {
        HttpServer server=HttpServer.create(new InetSocketAddress(bind,port),0);
        server.createContext("/health",x->handle(x,()->health(store,x)));
        server.createContext("/metrics",x->handle(x,()->{exactGet(x,"/metrics");respond(x,200,metrics(),"text/plain");}));
        server.createContext("/submissions", x->handle(x,()->submissions(store,x,tokens)));
        server.createContext("/events",x->handle(x,()->events(store,x)));
        server.setExecutor(Executors.newFixedThreadPool(8)); server.start();
        return server;
    }
    static void respond(HttpExchange x,int status,String body,String type) throws java.io.IOException {
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type",type+"; charset=utf-8");
        x.sendResponseHeaders(status,bytes.length); x.getResponseBody().write(bytes);
    }
    static void json(HttpExchange x,int status,Object ob) throws java.io.IOException {respond(x,status,JSON.writeValueAsString(ob),"application/json");}
    static void authorize(HttpExchange x,UnaryOperator<String> tokens,String key){
        String secret=tokens.apply(key), supplied=x.getRequestHeaders().getFirst("Authorization");
        if(secret==null||secret.isBlank()||supplied==null||!MessageDigest.isEqual(("Bearer "+secret).getBytes(StandardCharsets.UTF_8),supplied.getBytes(StandardCharsets.UTF_8))) throw new SecurityException("autorisation refusée");
    }
    static String string(JsonNode n,String k){JsonNode v=n.get(k);if(v==null||!v.isTextual())throw new IllegalArgumentException("champ requis : "+k);return v.asText();}
    static boolean bool(JsonNode n,String k){JsonNode v=n.get(k);if(v==null||!v.isBoolean())throw new IllegalArgumentException("booléen requis : "+k);return v.asBoolean();}
    @FunctionalInterface interface Route { void run() throws java.io.IOException; }
    /** Traduit les refus et les pannes en réponse JSON, pour toutes les routes de l'API. */
    static void handle(HttpExchange x,Route route) throws java.io.IOException {
        try(x) {
            try { route.run(); }
            catch(SecurityException e){json(x,403,Map.of("error",e.getMessage()));}
            catch(NoSuchElementException e){json(x,404,Map.of("error",e.getMessage()));}
            catch(UnsupportedOperationException e){json(x,405,Map.of("error",e.getMessage()));}
            catch(StorageException e){json(x,503,Map.of("error",e.getMessage()));}
            catch(IllegalStateException e){json(x,409,Map.of("error",e.getMessage()));}
            catch(IllegalArgumentException|com.fasterxml.jackson.core.JsonProcessingException e){json(x,400,Map.of("error","entrée invalide : "+e.getMessage()));}
        }
    }
    /** createContext accepte tout préfixe : on exige ici le chemin exact et la méthode GET. */
    static void exactGet(HttpExchange x,String route) {
        if(!x.getRequestURI().getPath().equals(route))throw new NoSuchElementException("route inconnue");
        if(!x.getRequestMethod().equals("GET"))throw new UnsupportedOperationException("GET requis");
    }
    static void health(SubmissionStore store,HttpExchange x) throws java.io.IOException {
        exactGet(x,"/health");
        long start=System.nanoTime();
        try{
            long delay=Long.parseLong(env("DEMO_DELAY_MS","0")); if(delay>0) Thread.sleep(delay);
            boolean healthy=store.healthy() && !Boolean.parseBoolean(env("DEMO_UNHEALTHY","false"));
            respond(x,healthy?200:503,healthy?"ok\n":"unhealthy\n","text/plain");
        } catch(InterruptedException e){Thread.currentThread().interrupt();} finally { observe(System.nanoTime()-start); }
    }
    static void events(SubmissionStore store,HttpExchange x) throws java.io.IOException {
        exactGet(x,"/events");
        json(x,200,store.events());
    }
    static void submissions(SubmissionStore store,HttpExchange x,UnaryOperator<String> tokens) throws java.io.IOException {
        String[] path=x.getRequestURI().getPath().split("/");
        // createContext accepte tout préfixe : /submissionsX doit rester inconnu.
        if(path.length<2||!path[1].equals("submissions"))throw new NoSuchElementException("route inconnue");
        String method=x.getRequestMethod();
        if(method.equals("GET")){
            if(path.length==2)json(x,200,store.list());
            else if(path.length==3)json(x,200,store.get(Long.parseLong(path[2])));
            else throw new NoSuchElementException("route inconnue");
            return;
        }
        if(!method.equals("POST")){json(x,405,Map.of("error","POST requis"));return;}
        byte[] raw=x.getRequestBody().readNBytes(16385);
        if(raw.length>16384)throw new IllegalArgumentException("requête trop grande");
        JsonNode n=JSON.readTree(raw); if(n==null||!n.isObject())throw new IllegalArgumentException("objet JSON requis");
        if(path.length==2){authorize(x,tokens,"TEAM_TOKEN");json(x,201,store.submit(string(n,"project"),string(n,"commit")));return;}
        if(path.length!=4)throw new NoSuchElementException("route inconnue");
        long id=Long.parseLong(path[2]);
        Submission result=switch(path[3]){
            case "build" -> {authorize(x,tokens,"CI_TOKEN");yield store.build(id,string(n,"commit"),string(n,"buildNumber"),bool(n,"passed"));}
            case "attest" -> {authorize(x,tokens,"CI_TOKEN");yield store.attest(id,string(n,"commit"),string(n,"buildNumber"),string(n,"digest"));}
            case "approve" -> {authorize(x,tokens,"REVIEW_TOKEN");yield store.approve(id,string(n,"digest"));}
            case "recipe" -> {authorize(x,tokens,"RECIPE_TOKEN");yield store.recipe(id,string(n,"digest"),bool(n,"healthy"));}
            case "label" -> {authorize(x,tokens,"LABEL_TOKEN");yield store.label(id);}
            default -> throw new NoSuchElementException("route inconnue");
        };
        json(x,200,result);
    }
}
