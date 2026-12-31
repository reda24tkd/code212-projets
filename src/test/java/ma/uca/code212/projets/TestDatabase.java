package ma.uca.code212.projets;

import org.testcontainers.containers.PostgreSQLContainer;

/** PostgreSQL de test : Testcontainers par défaut, instance dédiée si TEST_DB_URL est défini. */
final class TestDatabase implements AutoCloseable {
    final String url, user, password;
    private final PostgreSQLContainer<?> container;

    TestDatabase() {
        String external=System.getenv("TEST_DB_URL");
        if(external==null||external.isBlank()){
            container=new PostgreSQLContainer<>("postgres:16.6").withDatabaseName("test").withUsername("test").withPassword("test");
            container.start(); url=container.getJdbcUrl(); user=container.getUsername(); password=container.getPassword();
        }else{
            container=null; url=external;
            user=System.getenv().getOrDefault("TEST_DB_USER","code212");
            password=System.getenv().getOrDefault("TEST_DB_PASSWORD","");
        }
    }
    @Override public void close(){if(container!=null)container.stop();}
}
