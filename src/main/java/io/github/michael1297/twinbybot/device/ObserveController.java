package io.github.michael1297.twinbybot.device;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

import io.github.michael1297.twinbybot.observe.ObserveService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ObserveController {

    private final ObserveService observeService;

    @PostMapping("/observe")
    public ObserveResponse observe(@Valid @RequestBody ObserveRequest request) {
        return observeService.observe(request);
    }
}
