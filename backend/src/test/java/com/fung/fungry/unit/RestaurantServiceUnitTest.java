package com.fung.fungry.unit;

import com.fung.fungry.Enums.FoodCategory;
import com.fung.fungry.Enums.FoodType;
import com.fung.fungry.Enums.UserRole;
import com.fung.fungry.Exception.MenuItemException;
import com.fung.fungry.Exception.ResourceNotFoundException;
import com.fung.fungry.Exception.RestaurantOperationException;
import com.fung.fungry.Exception.UnauthorisedException;
import com.fung.fungry.Model.*;
import com.fung.fungry.ModelDTO.*;
import com.fung.fungry.Repository.MenuItemRepository;
import com.fung.fungry.Repository.RatingRepository;
import com.fung.fungry.Repository.RestaurantRepository;
import com.fung.fungry.Repository.UserRepository;
import com.fung.fungry.ServiceIMPL.RestaurantCacheHelper;
import com.fung.fungry.ServiceIMPL.RestaurantServiceIMPL;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pure Mockito unit tests for RestaurantServiceIMPL.
 * Covers RBAC/ownership isolation, rating math, pagination/sorting, menu management,
 * and edge-case fault probes.
 */
@ExtendWith(MockitoExtension.class)
class RestaurantServiceUnitTest {

    @Mock
    private RestaurantRepository restaurantRepository;
    @Mock
    private MenuItemRepository menuItemRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RestaurantCacheHelper restaurantCacheHelper;
    @Mock
    private RatingRepository ratingRepository;

    @InjectMocks
    private RestaurantServiceIMPL restaurantService;

    @Test
    @DisplayName("REST-01: Non-admin user cannot add a restaurant (throws UnauthorisedException)")
    void rest01_nonAdminCannotAddRestaurant() {
        User customer = buildUser(1L, UserRole.CUSTOMER);
        when(userRepository.findById(1L)).thenReturn(Optional.of(customer));

        RestaurantCreateDTO dto = buildRestaurantCreateDTO("Spice Hub");

        assertThatThrownBy(() -> restaurantService.addRestaurant(dto, 1L, 2L))
                .isInstanceOf(UnauthorisedException.class)
                .hasMessageContaining("ADMIN");

        verify(restaurantRepository, never()).save(any());
    }

    @Test
    @DisplayName("REST-02: Admin adds restaurant successfully with initialized zero Rating")
    void rest02_adminAddsRestaurantWithZeroRating() {
        User admin = buildUser(1L, UserRole.ADMIN);
        User owner = buildUser(2L, UserRole.RESTAURANT_OWNER);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(2L)).thenReturn(Optional.of(owner));
        when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(inv -> {
            Restaurant r = inv.getArgument(0);
            r.setRestaurantId(10L);
            return r;
        });

        RestaurantDTO created = restaurantService.addRestaurant(buildRestaurantCreateDTO("Biryani House"), 1L, 2L);

        assertThat(created.getRestaurantId()).isEqualTo(10L);
        assertThat(created.getName()).isEqualTo("Biryani House");
        assertThat(created.getRating()).isZero();
        verify(restaurantRepository).save(any(Restaurant.class));
    }

    @Test
    @DisplayName("REST-03: Adding restaurant for non-existent owner should throw ResourceNotFoundException (not raw NoSuchElementException)")
    void rest03_addRestaurantWithMissingOwnerShouldThrowResourceNotFoundException() {
        User admin = buildUser(1L, UserRole.ADMIN);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restaurantService.addRestaurant(buildRestaurantCreateDTO("Ghost Kitchen"), 1L, 999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("REST-04: Different RESTAURANT_OWNER cannot update another owner's restaurant (IDOR protection)")
    void rest04_otherOwnerCannotUpdateRestaurant() {
        User ownerA = buildUser(10L, UserRole.RESTAURANT_OWNER);
        User ownerB = buildUser(20L, UserRole.RESTAURANT_OWNER);
        Restaurant restaurantOfA = buildRestaurant(100L, "Owner A Bistro", ownerA);

        when(userRepository.findById(20L)).thenReturn(Optional.of(ownerB));
        when(restaurantRepository.findById(100L)).thenReturn(Optional.of(restaurantOfA));

        RestaurantUpdateDTO updateDTO = new RestaurantUpdateDTO();
        updateDTO.setName("Hijacked Name");
        updateDTO.setAddressDTO(buildAddressDTO());

        assertThatThrownBy(() -> restaurantService.updateRestaurant(updateDTO, 20L, 100L))
                .isInstanceOf(UnauthorisedException.class);

        verify(restaurantRepository, never()).save(any());
    }

    @Test
    @DisplayName("REST-05: Assigned owner can add a menu item to their own restaurant")
    void rest05_ownerCanAddMenuItem() {
        User owner = buildUser(10L, UserRole.RESTAURANT_OWNER);
        Restaurant restaurant = buildRestaurant(100L, "Pasta Place", owner);

        when(userRepository.findById(10L)).thenReturn(Optional.of(owner));
        when(restaurantRepository.findById(100L)).thenReturn(Optional.of(restaurant));

        MenuItemCreateDTO itemDTO = new MenuItemCreateDTO();
        itemDTO.setFoodName("Alfredo Pasta");
        itemDTO.setFoodCategory(FoodCategory.CONTINENTAL);
        itemDTO.setFoodType(FoodType.VEG);
        itemDTO.setPrice(299L);
        itemDTO.setAvailableQuantity(15);
        itemDTO.setIsAvailable(true);

        restaurantService.addItemInMenu(itemDTO, 100L, 10L);

        assertThat(restaurant.getMenuItems()).hasSize(1);
        assertThat(restaurant.getMenuItems().get(0).getName()).isEqualTo("Alfredo Pasta");
        verify(restaurantRepository).save(restaurant);
    }

    @Test
    @DisplayName("REST-06: Deleting a menu item that belongs to a different restaurant throws RestaurantOperationException")
    void rest06_deleteMenuItemFromWrongRestaurantThrowsException() {
        User admin = buildUser(1L, UserRole.ADMIN);
        Restaurant restA = buildRestaurant(100L, "Rest A", buildUser(10L, UserRole.RESTAURANT_OWNER));
        Restaurant restB = buildRestaurant(200L, "Rest B", buildUser(20L, UserRole.RESTAURANT_OWNER));

        MenuItem itemInB = new MenuItem();
        itemInB.setMenuItemId(50L);
        itemInB.setRestaurant(restB);

        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(menuItemRepository.findById(50L)).thenReturn(Optional.of(itemInB));
        when(restaurantRepository.findById(100L)).thenReturn(Optional.of(restA));

        assertThatThrownBy(() -> restaurantService.deleteItemInMenu(50L, 100L, 1L))
                .isInstanceOf(RestaurantOperationException.class)
                .hasMessageContaining("does not belong");

        verify(restaurantRepository, never()).save(any());
    }

    @Test
    @DisplayName("REST-07: Updating a non-existent menu item throws MenuItemException")
    void rest07_updateNonExistentMenuItemThrowsMenuItemException() {
        User admin = buildUser(1L, UserRole.ADMIN);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(menuItemRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restaurantService.updateItemInMenu(999L, 1L, new MenuItemDTO()))
                .isInstanceOf(MenuItemException.class);
    }

    @Test
    @DisplayName("REST-08: Rating outside [1, 5] throws RestaurantOperationException without touching DB")
    void rest08_invalidRatingRangeRejected() {
        assertThatThrownBy(() -> restaurantService.rateRestaurant(1L, 100L, 0))
                .isInstanceOf(RestaurantOperationException.class);

        assertThatThrownBy(() -> restaurantService.rateRestaurant(1L, 100L, 6))
                .isInstanceOf(RestaurantOperationException.class);

        verifyNoInteractions(restaurantRepository, ratingRepository);
    }

    @Test
    @DisplayName("REST-09: First rating on a restaurant with null Rating entity should return updated average in DTO (not 0.0)")
    void rest09_firstRatingOnNullRatingEntityShouldReturnNewAverageInDto() {
        Restaurant restaurant = buildRestaurant(100L, "Fresh Cafe", buildUser(2L, UserRole.RESTAURANT_OWNER));
        restaurant.setRating(null);

        when(restaurantRepository.findById(100L)).thenReturn(Optional.of(restaurant));
        when(ratingRepository.findByRestaurant(restaurant)).thenReturn(Optional.empty());

        RestaurantDTO result = restaurantService.rateRestaurant(5L, 100L, 5);

        verify(ratingRepository).save(any(Rating.class));
        assertThat(result.getRating())
                .as("Returned RestaurantDTO should reflect the newly saved rating (5.0), not stale 0.0")
                .isEqualTo(5.0);
    }

    @Test
    @DisplayName("REST-10: getAllRestaurantBy sorts descending by rating and safely returns empty list for out-of-range page")
    void rest10_getAllRestaurantsSortingAndOutOfRangePagination() {
        RestaurantDTO r1 = new RestaurantDTO();
        r1.setRestaurantId(1L);
        r1.setName("Alpha");
        r1.setRating(3.5);

        RestaurantDTO r2 = new RestaurantDTO();
        r2.setRestaurantId(2L);
        r2.setName("Beta");
        r2.setRating(4.9);

        RestaurantDTO r3 = new RestaurantDTO();
        r3.setRestaurantId(3L);
        r3.setName("Gamma");
        r3.setRating(4.2);

        when(restaurantCacheHelper.getAllRestaurantsRaw())
                .thenReturn(new RestaurantListResponse(List.of(r1, r2, r3)));

        List<RestaurantDTO> topTwo = restaurantService.getAllRestaurantBy(0, 2, "desc", "rating");
        assertThat(topTwo).extracting(RestaurantDTO::getName).containsExactly("Beta", "Gamma");

        List<RestaurantDTO> emptyPage = restaurantService.getAllRestaurantBy(5, 2, "asc", "name");
        assertThat(emptyPage).isEmpty();
    }

    private User buildUser(Long id, UserRole role) {
        User u = new User();
        u.setUserId(id);
        u.setRole(role);
        u.setUserMail("user" + id + "@fungry.test");
        return u;
    }

    private Restaurant buildRestaurant(Long id, String name, User owner) {
        Restaurant r = new Restaurant();
        r.setRestaurantId(id);
        r.setName(name);
        r.setOwner(owner);
        r.setMenuItems(new ArrayList<>());
        return r;
    }

    private RestaurantCreateDTO buildRestaurantCreateDTO(String name) {
        RestaurantCreateDTO dto = new RestaurantCreateDTO();
        dto.setName(name);
        dto.setCuisine("Indian");
        dto.setDescription("Authentic dishes");
        dto.setRestaurantAddressDTO(buildAddressDTO());
        return dto;
    }

    private RestaurantAddressDTO buildAddressDTO() {
        RestaurantAddressDTO addr = new RestaurantAddressDTO();
        addr.setStreet("MG Road");
        addr.setArea("Central");
        addr.setCity("Bengaluru");
        addr.setState("KA");
        addr.setZipcode(560001);
        return addr;
    }
}
