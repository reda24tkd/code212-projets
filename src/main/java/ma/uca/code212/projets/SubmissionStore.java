package ma.uca.code212.projets;

import org.flywaydb.core.Flyway;
import java.sql.*;
import java.util.*;
import java.util.function.Function;

public final class SubmissionStore {
    private final String url, user, password, schema;
    public SubmissionStore(String url, String user, String password, String schema) {
        if (!schema.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("schema invalide");
        this.url=url; this.user=user; this.password=password; this.schema=schema;
    }
    public void migrate() {
        Flyway.configure().dataSource(url,user,password).schemas(schema).defaultSchema(schema).load().migrate();
    }
    private Connection open() throws SQLException {
        Connection c=DriverManager.getConnection(url,user,password); c.setSchema(schema); return c;
    }
    public boolean healthy() {
        try(Connection c=open(); Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT 1 FROM submission LIMIT 1")) { return true; }
        catch(SQLException e) { return false; }
    }
    private static void require(boolean ok, String reason) { if(!ok) throw new IllegalStateException(reason); }
    private static void sha(String commit) { if(commit==null || !commit.matches("[0-9a-f]{40}")) throw new IllegalArgumentException("SHA Git complet requis"); }
    private static void digest(String digest) { if(digest==null || !digest.matches("sha256:[0-9a-f]{64}")) throw new IllegalArgumentException("digest SHA-256 requis"); }
    private static Submission read(ResultSet r) throws SQLException {
        return new Submission(r.getLong("id"),r.getString("project"),r.getString("revision").trim(),
            r.getString("status"),r.getString("build_number"),(Boolean)r.getObject("passed"),
            r.getString("attested_digest"),r.getString("approved_digest"),r.getBoolean("product_label"),
            r.getString("created_at"),r.getString("ready_at"));
    }
    @FunctionalInterface private interface Work<T> { T run(Connection c) throws SQLException; }
    private <T> T tx(Work<T> work) {
        try(Connection c=open()) {
            c.setAutoCommit(false);
            try { T result=work.run(c); c.commit(); return result; }
            catch(RuntimeException | SQLException e) { c.rollback(); throw e; }
        } catch(SQLException e) {
            if("23505".equals(e.getSQLState())) throw new IllegalStateException("révision déjà soumise",e);
            // Classe SQL 22 : donnée refusée par PostgreSQL (caractère nul, par exemple), pas une panne.
            if(e.getSQLState()!=null && e.getSQLState().startsWith("22")) throw new IllegalArgumentException("donnée refusée",e);
            throw new StorageException("stockage indisponible",e);
        }
    }
    private static int sql(Connection c,String text,Object... values) throws SQLException {
        try(PreparedStatement p=c.prepareStatement(text)) {
            for(int i=0;i<values.length;i++) p.setObject(i+1,values[i]);
            return p.executeUpdate();
        }
    }
    private static void event(Connection c,long id,String kind) throws SQLException {
        sql(c,"INSERT INTO submission_event(submission_id,kind) VALUES (?,?)",id,kind);
    }
    private static Submission load(Connection c,long id,boolean lock) throws SQLException {
        try(PreparedStatement p=c.prepareStatement("SELECT * FROM submission WHERE id=?"+(lock?" FOR UPDATE":""))) {
            p.setLong(1,id);
            try(ResultSet r=p.executeQuery()) { if(!r.next()) throw new NoSuchElementException("soumission inconnue"); return read(r); }
        }
    }
    public Submission submit(String project,String commit) {
        sha(commit); if(project==null || project.isBlank() || project.length()>100) throw new IllegalArgumentException("projet invalide");
        return tx(c->{
            long id;
            try(PreparedStatement p=c.prepareStatement("INSERT INTO submission(project,revision,status) VALUES (?,?,'VERIFYING') RETURNING id")){
                p.setString(1,project); p.setString(2,commit);
                try(ResultSet r=p.executeQuery()){r.next(); id=r.getLong(1);}
            }
            event(c,id,"SUBMITTED"); return load(c,id,false);
        });
    }
    public Submission get(long id) { return tx(c->load(c,id,false)); }
    public List<Submission> list() {
        return tx(c->{List<Submission> all=new ArrayList<>();
            try(Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT * FROM submission ORDER BY id")){
                while(r.next()) all.add(read(r));
            } return all;
        });
    }
    public Submission build(long id,String commit,String number,boolean passed) {
        sha(commit); if(number==null || number.isBlank() || number.length()>100) throw new IllegalArgumentException("build invalide");
        return tx(c->{
            Submission current=load(c,id,true);
            require(current.commit().equals(commit),"SHA différent de la soumission");
            if(number.equals(current.buildNumber()) && Objects.equals(current.passed(),passed)) return current;
            require(current.status().equals("VERIFYING"),"résultat déjà fixé : soumettre une nouvelle révision");
            String state=passed?"VERIFIED":"TO_FIX";
            sql(c,"UPDATE submission SET status=?,build_number=?,passed=? WHERE id=?",state,number,passed,id);
            event(c,id,state); return load(c,id,false);
        });
    }
    public Submission attest(long id,String commit,String number,String digest) {
        sha(commit); digest(digest);
        return tx(c->{
            Submission s=load(c,id,true);
            require(s.commit().equals(commit)&&Objects.equals(s.buildNumber(),number),"provenance étrangère");
            if (Objects.equals(s.attestedDigest(),digest)) return s;
            require(s.status().equals("VERIFIED") && s.attestedDigest()==null,"attestation interdite");
            sql(c,"UPDATE submission SET attested_digest=? WHERE id=?",digest,id);
            event(c,id,"ATTESTED"); return load(c,id,false);
        });
    }
    public Submission approve(long id,String digest) {
        digest(digest);
        return tx(c->{
            Submission s=load(c,id,true);
            require(s.status().equals("VERIFIED"),"seule une révision VERIFIED peut être approuvée");
            require(digest.equals(s.attestedDigest()),"digest non attesté");
            sql(c,"UPDATE submission SET status='DEPLOYING',approved_digest=? WHERE id=?",digest,id);
            event(c,id,"DEPLOYING"); return load(c,id,false);
        });
    }
    public Submission recipe(long id,String actualDigest,boolean healthy) {
        digest(actualDigest);
        return tx(c->{
            Submission s=load(c,id,true); require(s.status().equals("DEPLOYING"),"recette non autorisée");
            boolean ok=healthy && actualDigest.equals(s.approvedDigest());
            String state=ok?"READY":"DEPLOY_FAILED";
            sql(c,"UPDATE submission SET status=?,ready_at="+(ok?"now()":"NULL")+" WHERE id=?",state,id);
            event(c,id,state); return load(c,id,false);
        });
    }
    public Submission label(long id) {
        return tx(c->{
            Submission s=load(c,id,true); require(s.status().equals("READY"),"label réservé à READY");
            if(s.productLabel()) return s;
            sql(c,"UPDATE submission SET product_label=true WHERE id=?",id);
            event(c,id,"LABEL"); return load(c,id,false);
        });
    }
    public List<Map<String,Object>> events(){
        return tx(c->{List<Map<String,Object>> events=new ArrayList<>();
            try(Statement s=c.createStatement();ResultSet r=s.executeQuery("SELECT e.submission_id,e.kind,e.happened_at,s.project,s.revision,s.build_number,s.approved_digest FROM submission_event e JOIN submission s ON s.id=e.submission_id ORDER BY e.id")){
                while(r.next()){Map<String,Object> m=new LinkedHashMap<>();
                    for(int i=1;i<=7;i++)m.put(r.getMetaData().getColumnLabel(i),r.getObject(i)==null?null:r.getString(i));events.add(m);}
            } return events;
        });
    }
}
