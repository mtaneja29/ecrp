package io.github.mtaneja29.ecrp.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.entity.Role;

import jakarta.servlet.http.HttpServletRequest;

@Controller
public class HomeController {

    private final CustomerRepository customerRepository;

    @Autowired
    public HomeController(CustomerRepository theCustomerRepository) {
        customerRepository = theCustomerRepository;
    }

    // no data yet -> an admin starts at upload; for everyone else the dashboard is home
    @GetMapping("/")
    public String home(HttpServletRequest theRequest) {
        if (theRequest.isUserInRole(Role.ADMIN.name()) && customerRepository.count() == 0) {
            return "redirect:/upload";
        }
        return "redirect:/dashboard";
    }
}
