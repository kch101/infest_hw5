package ru.macrolab;

import java.util.List;

public record Lesson(String slug, String number, String category, String title, String description,
                     String duration, List<Section> sections, String question, List<String> answers,
                     int correct, String explanation) {
    public record Section(String title, String text) {}
}
