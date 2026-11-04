package io.github.michael1297.twinbybot.device;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.michael1297.twinbybot.observe.ObserveService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
public class ObserveController {

    private final ObserveService observeService;

    public ObserveController(ObserveService observeService) {
        this.observeService = observeService;
    }

    @PostMapping("/observe")
    public ObserveResponse observe(@Valid @RequestBody ObserveRequest request) {
        return observeService.observe(request);
    }
}
