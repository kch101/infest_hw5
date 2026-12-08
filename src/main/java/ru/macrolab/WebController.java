package ru.macrolab;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class WebController {
    private final Lessons lessons;
    private final LearningStore store;
    public WebController(Lessons lessons, LearningStore store) { this.lessons = lessons; this.store = store; }

    @ModelAttribute
    void common(Model model, @AuthenticationPrincipal OidcUser user) {
        model.addAttribute("lessons", lessons.all());
        if (user != null) {
            model.addAttribute("displayName", Optional.ofNullable(user.getPreferredUsername()).orElse("Участник"));
            model.addAttribute("completed", store.completed(user.getSubject()));
        }
    }

    @GetMapping("/")
    String landing() { store.visit("/"); return "index"; }
    @GetMapping("/login")
    String login() { return "redirect:/oauth2/authorization/keycloak"; }
    @GetMapping("/dashboard")
    String dashboard() { store.visit("/dashboard"); return "dashboard"; }
    @GetMapping("/learn/{slug}")
    String lesson(@PathVariable String slug, Model model) {
        var lesson = lessons.find(slug).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        store.visit("/learn/" + lesson.slug());
        model.addAttribute("lesson", lesson);
        return "lesson";
    }
    @PostMapping("/learn/{slug}/answer")
    String answer(@PathVariable String slug, @RequestParam int answer,
                  @AuthenticationPrincipal OidcUser user, Model model) {
        var lesson = lessons.find(slug).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (answer < 0 || answer >= lesson.answers().size()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        boolean correct = answer == lesson.correct();
        if (correct) store.complete(user.getSubject(), slug);
        model.addAttribute("completed", store.completed(user.getSubject()));
        model.addAttribute("lesson", lesson);
        model.addAttribute("correct", correct);
        model.addAttribute("submitted", answer);
        return "lesson";
    }
    @GetMapping("/admin")
    String admin(Model model) { model.addAttribute("stats", store.stats()); return "admin"; }

    @GetMapping("/api/me") @ResponseBody
    Map<String,Object> me(@AuthenticationPrincipal OidcUser user, Authentication auth) {
        return Map.of("username", Optional.ofNullable(user.getPreferredUsername()).orElse("Участник"),
            "roles", auth.getAuthorities().stream().map(a -> a.getAuthority()).filter(r -> r.startsWith("ROLE_")).toList(),
            "completed", store.completed(user.getSubject()));
    }
    @GetMapping("/api/admin/stats") @ResponseBody
    Map<String,Object> stats() { return store.stats(); }
}
