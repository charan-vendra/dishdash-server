package in.dishdash.restaurant.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.restaurant.menu.MenuDtos.Category;
import in.dishdash.restaurant.menu.MenuDtos.CreateCategory;
import in.dishdash.restaurant.menu.MenuDtos.Creating;
import in.dishdash.restaurant.menu.MenuDtos.Item;
import in.dishdash.restaurant.menu.MenuDtos.ItemInput;
import in.dishdash.restaurant.menu.MenuDtos.Menu;
import in.dishdash.restaurant.menu.MenuDtos.SetAvailability;
import in.dishdash.restaurant.menu.MenuDtos.UpdateCategory;
import in.dishdash.restaurant.menu.MenuService;
import jakarta.validation.Valid;
import jakarta.validation.groups.Default;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@UserTypes(UserType.RESTAURANT_STAFF)
@RequestMapping("/api/v1/restaurant/menu")
@RequiredArgsConstructor
public class MenuController {
    private final MenuService menu;

    @GetMapping
    Menu get(AuthenticatedUser user) {
        return menu.mine(user.id());
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    Category createCategory(AuthenticatedUser user, @Valid @RequestBody CreateCategory dto) {
        return menu.createCategory(user.id(), dto);
    }

    @PatchMapping("/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateCategory(AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody UpdateCategory dto) {
        menu.updateCategory(user.id(), id, dto);
    }

    /** Also removes the items inside it. */
    @DeleteMapping("/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(AuthenticatedUser user, @PathVariable UUID id) {
        menu.deleteCategory(user.id(), id);
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    Item createItem(
            AuthenticatedUser user, @Validated({Default.class, Creating.class}) @RequestBody ItemInput dto) {
        return menu.createItem(user.id(), dto);
    }

    @PatchMapping("/items/{id}")
    Item updateItem(AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody ItemInput dto) {
        return menu.updateItem(user.id(), id, dto);
    }

    @PutMapping("/items/{id}/availability")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setAvailability(AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody SetAvailability dto) {
        menu.setAvailability(user.id(), id, dto.isAvailable());
    }

    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteItem(AuthenticatedUser user, @PathVariable UUID id) {
        menu.deleteItem(user.id(), id);
    }
}
