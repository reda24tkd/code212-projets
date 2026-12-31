package ma.uca.code212.projets;

public record Submission(long id, String project, String commit, String status, String buildNumber,
                         Boolean passed, String attestedDigest, String approvedDigest, boolean productLabel,
                         String createdAt, String readyAt) {}
