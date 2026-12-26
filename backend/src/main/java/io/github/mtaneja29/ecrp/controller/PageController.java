package io.github.mtaneja29.ecrp.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The website is one file, index.html; its JavaScript reads the address and shows the right page.
 * So every page address gets that file. Spring Boot itself serves / and the files with an extension.
 */
@Controller
public class PageController {

    // [^.]+ = any name without a dot, so a missing picture or script is a 404 and not the page.
    // (?!api$|swagger-ui$) = but not these two, they are not pages. Longer addresses, such as
    // /api/customers, don't match either: {page} is only one part of an address
    @GetMapping({"/{page:(?!api$|swagger-ui$)[^.]+}", "/customers/{id}"})
    public String showPage() {
        return "forward:/index.html";
    }
}
