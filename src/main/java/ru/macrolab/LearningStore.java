package ru.macrolab;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LearningStore {
    private final JdbcTemplate db;
    public LearningStore(JdbcTemplate db) { this.db = db; }
    public Set<String> completed(String subject) {
        return new HashSet<>(db.queryForList("SELECT lesson FROM lesson_progress WHERE subject = ?", String.class, subject));
    }
    public void complete(String subject, String lesson) {
        db.update("INSERT INTO lesson_progress(subject, lesson) VALUES (?, ?) ON CONFLICT DO NOTHING", subject, lesson);
    }
    public void visit(String path) {
        db.update("INSERT INTO daily_visits(day,path,views) VALUES (CURRENT_DATE,?,1) ON CONFLICT(day,path) DO UPDATE SET views=daily_visits.views+1", path);
        db.update("DELETE FROM daily_visits WHERE day <= CURRENT_DATE - 30");
    }
    public Map<String,Object> stats() {
        db.update("DELETE FROM daily_visits WHERE day <= CURRENT_DATE - 30");
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("views", db.queryForObject("SELECT COALESCE(SUM(views),0) FROM daily_visits", Long.class));
        result.put("today", db.queryForObject("SELECT COALESCE(SUM(views),0) FROM daily_visits WHERE day=CURRENT_DATE", Long.class));
        result.put("learners", db.queryForObject("SELECT COUNT(DISTINCT subject) FROM lesson_progress", Long.class));
        result.put("completions", db.queryForObject("SELECT COUNT(*) FROM lesson_progress", Long.class));
        result.put("pages", db.queryForList("SELECT path,SUM(views) AS views FROM daily_visits GROUP BY path ORDER BY views DESC"));
        result.put("days", db.queryForList("SELECT day,SUM(views) AS views FROM daily_visits GROUP BY day ORDER BY day DESC LIMIT 7"));
        return result;
    }
}
