package com.fung.fungry.unit;

import com.fung.fungry.Exception.CartOperationException;
import com.fung.fungry.Exception.MenuItemException;
import com.fung.fungry.Model.Cart;
import com.fung.fungry.Model.CartItem;
import com.fung.fungry.Model.MenuItem;
import com.fung.fungry.Model.Restaurant;
import com.fung.fungry.Model.User;
import com.fung.fungry.ModelDTO.CartDTO;
import com.fung.fungry.Repository.CartItemRepository;
import com.fung.fungry.Repository.CartRepository;
import com.fung.fungry.Repository.MenuItemRepository;
import com.fung.fungry.Repository.UserRepository;
import com.fung.fungry.ServiceIMPL.CartServiceIMPL;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pure Mockito unit tests for CartServiceIMPL.
 * Covers pricing/total math, single-restaurant enforcement, stock guards,
 * cross-user IDOR protection, and null/stale-state edge cases.
 */
@ExtendWith(MockitoExtension.class)
class CartServiceUnitTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private CartRepository cartRepository;
    @Mock
    private MenuItemRepository menuItemRepository;
    @Mock
    private CartItemRepository cartItemRepository;

    @InjectMocks
    private CartServiceIMPL cartService;

    @Test
    @DisplayName("CART-01: Adding new item and adding same item again increments quantity and recalculates totalAmt")
    void cart01_addToCartCreatesAndIncrementsQuantityAndTotal() {
        User user = buildUserWithCart(1L, 10L);
        Restaurant rest = buildRestaurant(100L, "Pizza Planet");
        MenuItem pizza = buildMenuItem(50L, "Margherita", 250L, 10, true, rest);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUser_UserId(1L)).thenReturn(Optional.of(user.getCart()));
        when(menuItemRepository.findById(50L)).thenReturn(Optional.of(pizza));

        cartService.addToCart(1L, 50L);
        assertThat(user.getCart().getCartItems()).hasSize(1);
        assertThat(user.getCart().getCartItems().get(0).getQuantity()).isEqualTo(1);
        assertThat(user.getCart().getTotalAmt()).isEqualTo(250L);

        cartService.addToCart(1L, 50L);
        assertThat(user.getCart().getCartItems()).hasSize(1);
        assertThat(user.getCart().getCartItems().get(0).getQuantity()).isEqualTo(2);
        assertThat(user.getCart().getTotalAmt()).isEqualTo(500L);
    }

    @Test
    @DisplayName("CART-02: Adding an unavailable menu item throws MenuItemException")
    void cart02_addUnavailableItemThrowsMenuItemException() {
        User user = buildUserWithCart(1L, 10L);
        Restaurant rest = buildRestaurant(100L, "Pizza Planet");
        MenuItem soldOut = buildMenuItem(50L, "Truffle Pizza", 500L, 5, false, rest);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUser_UserId(1L)).thenReturn(Optional.of(user.getCart()));
        when(menuItemRepository.findById(50L)).thenReturn(Optional.of(soldOut));

        assertThatThrownBy(() -> cartService.addToCart(1L, 50L))
                .isInstanceOf(MenuItemException.class)
                .hasMessageContaining("Unavailable");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("CART-03: Adding item from a different restaurant while cart is non-empty throws CartOperationException")
    void cart03_crossRestaurantAddThrowsCartOperationException() {
        User user = buildUserWithCart(1L, 10L);
        Restaurant restA = buildRestaurant(100L, "Burger Barn");
        Restaurant restB = buildRestaurant(200L, "Sushi Spot");

        MenuItem burger = buildMenuItem(50L, "Cheese Burger", 180L, 10, true, restA);
        MenuItem sushi = buildMenuItem(60L, "Salmon Roll", 320L, 10, true, restB);

        CartItem existing = new CartItem();
        existing.setCartItemId(1L);
        existing.setCart(user.getCart());
        existing.setMenuItem(burger);
        existing.setQuantity(1);
        user.getCart().getCartItems().add(existing);
        user.getCart().setRestaurant(restA);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUser_UserId(1L)).thenReturn(Optional.of(user.getCart()));
        when(menuItemRepository.findById(60L)).thenReturn(Optional.of(sushi));

        assertThatThrownBy(() -> cartService.addToCart(1L, 60L))
                .isInstanceOf(CartOperationException.class)
                .hasMessageContaining("Burger Barn");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("CART-04: updateItemQuantityByOne blocks incrementing beyond availableQuantity")
    void cart04_updateQuantityPastStockThrowsCartOperationException() {
        User user = buildUserWithCart(1L, 10L);
        Restaurant rest = buildRestaurant(100L, "Taco Town");
        MenuItem taco = buildMenuItem(50L, "Fish Taco", 120L, 2, true, rest);

        CartItem item = new CartItem();
        item.setCartItemId(77L);
        item.setCart(user.getCart());
        item.setMenuItem(taco);
        item.setQuantity(2); // already at max stock (2)
        user.getCart().getCartItems().add(item);

        when(cartRepository.findByUser_UserId(1L)).thenReturn(Optional.of(user.getCart()));

        assertThatThrownBy(() -> cartService.updateItemQuantityByOne(77L, 1L))
                .isInstanceOf(CartOperationException.class);

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("CART-05: Removing a CartItem belonging to another user throws CartOperationException (IDOR guard)")
    void cart05_removeAnotherUsersCartItemThrowsCartOperationException() {
        User userA = buildUserWithCart(1L, 10L);
        User userB = buildUserWithCart(2L, 20L);

        CartItem itemInCartB = new CartItem();
        itemInCartB.setCartItemId(99L);
        itemInCartB.setCart(userB.getCart());

        when(userRepository.findById(1L)).thenReturn(Optional.of(userA));
        when(cartItemRepository.findById(99L)).thenReturn(Optional.of(itemInCartB));

        assertThatThrownBy(() -> cartService.removeItem(1L, 99L))
                .isInstanceOf(CartOperationException.class)
                .hasMessageContaining("Mismatch");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("CART-06: addToCart when cart.getCartItems() is null must initialize list without NullPointerException")
    void cart06_addToCartWithNullCartItemsListShouldNotThrowNpe() {
        User user = buildUserWithCart(1L, 10L);
        user.getCart().setCartItems(null); // simulates uninitialized/null list

        Restaurant rest = buildRestaurant(100L, "Noodle Bar");
        MenuItem ramen = buildMenuItem(50L, "Ramen", 300L, 5, true, rest);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUser_UserId(1L)).thenReturn(Optional.of(user.getCart()));
        when(menuItemRepository.findById(50L)).thenReturn(Optional.of(ramen));

        cartService.addToCart(1L, 50L);

        assertThat(user.getCart().getCartItems()).hasSize(1);
        assertThat(user.getCart().getTotalAmt()).isEqualTo(300L);
    }

    @Test
    @DisplayName("CART-07: addToCart must reject out-of-stock item (availableQuantity == 0) even if isAvailable is true")
    void cart07_addToCartMustRejectZeroStockItem() {
        User user = buildUserWithCart(1L, 10L);
        Restaurant rest = buildRestaurant(100L, "Bakery");
        MenuItem cake = buildMenuItem(50L, "Cheesecake", 220L, 0, true, rest);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUser_UserId(1L)).thenReturn(Optional.of(user.getCart()));
        when(menuItemRepository.findById(50L)).thenReturn(Optional.of(cake));

        assertThatThrownBy(() -> cartService.addToCart(1L, 50L))
                .isInstanceOf(CartOperationException.class);
    }

    @Test
    @DisplayName("CART-08: clearAll must clear items, reset totalAmt to 0, AND reset cart.restaurant to null")
    void cart08_clearAllShouldResetRestaurantToNull() {
        User user = buildUserWithCart(1L, 10L);
        Restaurant rest = buildRestaurant(100L, "Dosa Corner");
        MenuItem dosa = buildMenuItem(50L, "Masala Dosa", 110L, 10, true, rest);

        CartItem item = new CartItem();
        item.setCartItemId(1L);
        item.setCart(user.getCart());
        item.setMenuItem(dosa);
        item.setQuantity(1);
        user.getCart().getCartItems().add(item);
        user.getCart().setRestaurant(rest);
        user.getCart().setTotalAmt(110L);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findById(10L)).thenReturn(Optional.of(user.getCart()));

        CartDTO result = cartService.clearAll(1L);

        assertThat(result.getCartItemDTOS()).isEmpty();
        assertThat(result.getTotalAmt()).isZero();
        assertThat(user.getCart().getRestaurant())
                .as("Cleared cart should not retain stale restaurant reference")
                .isNull();
        assertThat(result.getRestaurantName()).isNull();
    }

    private User buildUserWithCart(Long userId, Long cartId) {
        User u = new User();
        u.setUserId(userId);
        Cart c = new Cart();
        c.setCartId(cartId);
        c.setUser(u);
        c.setTotalAmt(0L);
        c.setCartItems(new ArrayList<>());
        u.setCart(c);
        return u;
    }

    private Restaurant buildRestaurant(Long id, String name) {
        Restaurant r = new Restaurant();
        r.setRestaurantId(id);
        r.setName(name);
        return r;
    }

    private MenuItem buildMenuItem(Long id, String name, Long price, int stock, boolean available, Restaurant rest) {
        MenuItem m = new MenuItem();
        m.setMenuItemId(id);
        m.setName(name);
        m.setPrice(price);
        m.setAvailableQuantity(stock);
        m.setIsAvailable(available);
        m.setRestaurant(rest);
        return m;
    }
}
