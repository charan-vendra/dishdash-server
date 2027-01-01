package in.dishdash.common.clients;

import java.util.List;
import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "delivery-service", contextId = "delivery")
public interface DeliveryClient {
    record Count(int count) {}

    /** Online partners who could take an order from this point, nearest first (at most 50). */
    @GetMapping("/internal/partners/near")
    List<UUID> near(@RequestParam("latitude") double latitude, @RequestParam("longitude") double longitude);

    @GetMapping("/internal/partners/available-count")
    Count available();
}
