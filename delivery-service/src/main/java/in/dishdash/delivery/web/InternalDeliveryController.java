package in.dishdash.delivery.web;

import in.dishdash.common.clients.DeliveryClient.Count;
import in.dishdash.delivery.dispatch.DispatchService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For the other services: see DeliveryClient. */
@RestController
@RequestMapping("/internal/partners")
@RequiredArgsConstructor
public class InternalDeliveryController {
    private final DispatchService dispatch;

    @GetMapping("/near")
    List<UUID> near(@RequestParam double latitude, @RequestParam double longitude) {
        return dispatch.near(latitude, longitude);
    }

    @GetMapping("/available-count")
    Count available() {
        return new Count(dispatch.countAvailable());
    }
}
