package dev.santhoshle.term5250.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.http.HttpStatus;

import dev.santhoshle.term5250.web.config.SystemDefinition;
import dev.santhoshle.term5250.web.config.SystemRegistry;

/**
 * Thymeleaf page routes. The system list on the index page is rendered server-side from
 * {@link SystemRegistry} directly (not fetched by the browser), even though the same data
 * is also exposed via {@code /api/systems} for the frontend's own use.
 */
@Controller
public class IndexController {

    private final SystemRegistry systemRegistry;

    public IndexController(SystemRegistry systemRegistry) {
        this.systemRegistry = systemRegistry;
    }

    @GetMapping("/")
    public String index(Model model, RedirectAttributes redirect) {
        var systems = systemRegistry.listSystems();
        if (systems.size() == 1) {
            // Nothing to choose, so go straight to the terminal.
            redirect.addAttribute("system", systems.iterator().next().id());
            return "redirect:/terminal";
        }
        model.addAttribute("systems", systems);
        return "index";
    }

    @GetMapping("/terminal")
    public String terminal(@RequestParam("system") String systemId, Model model) {
        SystemDefinition system = systemRegistry.find(systemId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown system id: " + systemId));
        model.addAttribute("system", system);
        model.addAttribute("singleSystem", systemRegistry.listSystems().size() == 1);
        return "terminal";
    }
}
