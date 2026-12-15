package com.example.islab1.websocket;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/api/editing")
@RequiredArgsConstructor
public class EditingRestController {

    private final EditingController editingController;

    @GetMapping("/{id}")
    public EditingController.EditingState status(@PathVariable Integer id) {
        return editingController.state(id);
    }
}
