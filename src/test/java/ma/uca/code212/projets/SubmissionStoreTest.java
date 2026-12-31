package ma.uca.code212.projets;
import org.junit.jupiter.api.*;
import org.testcontainers.containers.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import java.sql.*;
import java.util.UUID;

class SubmissionStoreTest {
    static PostgreSQLContainer<?> container;
    static String url,user,password;
    SubmissionStore store;
    String schema;
    static final String A="a".repeat(40), B="b".repeat(40), C="c".repeat(40);
    static final String X="sha256:"+"1".repeat(64), Y="sha256:"+"2".repeat(64);
    @BeforeAll static void database(){
        url=System.getenv("TEST_DB_URL");
        if(url==null||url.isBlank()){
            container=new PostgreSQLContainer<>("postgres:16.6").withDatabaseName("test").withUsername("test").withPassword("test");
            container.start(); url=container.getJdbcUrl();user=container.getUsername();password=container.getPassword();
        }else{user=System.getenv().getOrDefault("TEST_DB_USER","code212");password=System.getenv().getOrDefault("TEST_DB_PASSWORD","");}
    }
    @BeforeEach void init(){
        schema="test_"+UUID.randomUUID().toString().replace("-","");
        store=new SubmissionStore(url,user,password,schema);
        store.migrate();
    }
    @AfterEach void cleanup() throws SQLException {
        if(schema!=null)try(Connection c=DriverManager.getConnection(url,user,password);Statement s=c.createStatement()){s.execute("DROP SCHEMA IF EXISTS "+schema+" CASCADE");}
    }
    @AfterAll static void close(){if(container!=null)container.stop();}
    @Test void versionsDistinctesEtUnicite(){
        var v1=store.submit("alpha",A);var v2=store.submit("alpha",B);
        assertNotEquals(v1.id(),v2.id());
        assertThrows(IllegalStateException.class,()->store.submit("alpha",A));
        assertEquals("TO_FIX",store.build(v1.id(),A,"1",false).status());
        assertEquals("VERIFIED",store.build(v2.id(),B,"2",true).status());
        assertEquals(2,store.list().size());
    }
    @Test void resultatAutreShaRefuse(){
        var s=store.submit("alpha",A);
        assertThrows(IllegalStateException.class,()->store.build(s.id(),B,"1",true));
        assertEquals("VERIFYING",store.get(s.id()).status());
    }
    @Test void idempotenceDuBuild(){
        long id=store.submit("alpha",A).id();
        assertEquals(store.build(id,A,"1",true),store.build(id,A,"1",true));
        assertEquals(2,store.events().size());
        assertThrows(IllegalStateException.class,()->store.build(id,A,"1",false));
    }
    @Test void provenanceEtLabel(){
        long id=store.submit("alpha",B).id();
        assertThrows(IllegalStateException.class,()->store.label(id));
        store.build(id,B,"2",true);
        assertThrows(IllegalStateException.class,()->store.attest(id,A,"2",X));
        store.attest(id,B,"2",X);
        assertThrows(IllegalStateException.class,()->store.approve(id,Y));
        assertEquals("DEPLOYING",store.approve(id,X).status());
        assertThrows(IllegalStateException.class,()->store.label(id));
        assertEquals("READY",store.recipe(id,X,true).status());
        assertTrue(store.label(id).productLabel());
        assertEquals(X,store.get(id).approvedDigest());
    }
    @Test void mauvaiseImageOuSanteRefuse(){
        long id=store.submit("alpha",C).id();
        store.build(id,C,"3",true);store.attest(id,C,"3",Y);store.approve(id,Y);
        assertEquals("DEPLOY_FAILED",store.recipe(id,X,true).status());
        assertThrows(IllegalStateException.class,()->store.label(id));
        long id2=store.submit("beta",C).id();
        store.build(id2,C,"4",true);store.attest(id2,C,"4",Y);store.approve(id2,Y);
        assertEquals("DEPLOY_FAILED",store.recipe(id2,Y,false).status());
    }
    @Test void persistApresReconnexion(){
        long id=store.submit("alpha",A).id();
        store.build(id,A,"1",true);
        var other=new SubmissionStore(url,user,password,schema);
        assertEquals("1",other.get(id).buildNumber());
        assertEquals(A,other.get(id).commit());
    }
}
