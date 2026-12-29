package com.fung.fungry.unit;

import com.fung.fungry.Exception.ResourceNotFoundException;
import com.fung.fungry.Exception.UnauthorisedException;
import com.fung.fungry.Model.Address;
import com.fung.fungry.Model.User;
import com.fung.fungry.ModelDTO.AddressCreateDTO;
import com.fung.fungry.ModelDTO.AddressDTO;
import com.fung.fungry.Repository.AddressRepository;
import com.fung.fungry.Repository.UserRepository;
import com.fung.fungry.ServiceIMPL.AddressServiceIMPL;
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
 * Pure Mockito unit tests for AddressServiceIMPL.
 * Covers CRUD mapping, ownership/IDOR isolation across users, and missing resource errors.
 */
@ExtendWith(MockitoExtension.class)
class AddressServiceUnitTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private AddressRepository addressRepository;

    @InjectMocks
    private AddressServiceIMPL addressService;

    @Test
    @DisplayName("ADDR-01: createAddress maps all fields, attaches address to user, and saves")
    void addr01_createAddressMapsAndSaves() {
        User user = buildUser(1L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        AddressCreateDTO dto = new AddressCreateDTO();
        dto.setAddress("221B Baker Street");
        dto.setState("Karnataka");
        dto.setLandMark("Near Metro");
        dto.setHouseNumber(221);
        dto.setZipCode(560001);

        AddressDTO created = addressService.createAddress(dto, 1L);

        assertThat(created.getAddress()).isEqualTo("221B Baker Street");
        assertThat(created.getState()).isEqualTo("Karnataka");
        assertThat(created.getLandMark()).isEqualTo("Near Metro");
        assertThat(created.getHouseNumber()).isEqualTo(221);
        assertThat(created.getZipCode()).isEqualTo(560001);
        assertThat(user.getAddressList()).hasSize(1);
        verify(userRepository).save(user);
    }

    @Test
    @DisplayName("ADDR-02: createAddress throws ResourceNotFoundException when user does not exist")
    void addr02_createAddressMissingUserThrowsNotFound() {
        when(userRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> addressService.createAddress(new AddressCreateDTO(), 404L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("ADDR-03: Owner can update their own address")
    void addr03_ownerUpdatesOwnAddress() {
        User owner = buildUser(1L);
        Address existing = buildAddress(10L, owner, "Old Street");

        when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
        when(addressRepository.findById(10L)).thenReturn(Optional.of(existing));

        AddressDTO update = new AddressDTO();
        update.setAddress("New Avenue");
        update.setState("Maharashtra");
        update.setLandMark("Mall");
        update.setHouseNumber(42);
        update.setZipCode(400001);

        AddressDTO updated = addressService.updateAddress(10L, 1L, update);

        assertThat(updated.getAddress()).isEqualTo("New Avenue");
        assertThat(updated.getZipCode()).isEqualTo(400001);
        verify(addressRepository).save(existing);
    }

    @Test
    @DisplayName("ADDR-04: Another user cannot read, update, or delete someone else's address (IDOR protection)")
    void addr04_otherUserCannotReadUpdateOrDeleteAddress() {
        User owner = buildUser(1L);
        User attacker = buildUser(2L);
        Address ownerAddress = buildAddress(10L, owner, "Private Home");

        when(userRepository.findById(2L)).thenReturn(Optional.of(attacker));
        when(addressRepository.findById(10L)).thenReturn(Optional.of(ownerAddress));

        assertThatThrownBy(() -> addressService.getAddressByAddressId(10L, 2L))
                .isInstanceOf(UnauthorisedException.class);

        assertThatThrownBy(() -> addressService.updateAddress(10L, 2L, new AddressDTO()))
                .isInstanceOf(UnauthorisedException.class);

        assertThatThrownBy(() -> addressService.deleteAddress(10L, 2L))
                .isInstanceOf(UnauthorisedException.class);

        verify(addressRepository, never()).save(any());
        verify(addressRepository, never()).delete(any());
        assertThat(ownerAddress.getAddress()).isEqualTo("Private Home");
    }

    @Test
    @DisplayName("ADDR-05: Owner can delete their own address and list remaining addresses")
    void addr05_ownerDeletesAddressAndListsRemaining() {
        User owner = buildUser(1L);
        Address addr1 = buildAddress(10L, owner, "Home");
        Address addr2 = buildAddress(11L, owner, "Office");
        owner.getAddressList().add(addr1);
        owner.getAddressList().add(addr2);

        when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
        when(addressRepository.findById(10L)).thenReturn(Optional.of(addr1));

        addressService.deleteAddress(10L, 1L);

        verify(addressRepository).delete(addr1);
        verify(userRepository).save(owner);

        List<AddressDTO> remaining = addressService.getAddressByUserId(1L);
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).getAddress()).isEqualTo("Office");
    }

    private User buildUser(Long id) {
        User u = new User();
        u.setUserId(id);
        u.setAddressList(new ArrayList<>());
        return u;
    }

    private Address buildAddress(Long id, User owner, String street) {
        Address a = new Address();
        a.setAddressId(id);
        a.setUser(owner);
        a.setAddress(street);
        a.setState("KA");
        a.setZipcode(560001);
        a.setHouseNumber(1);
        return a;
    }
}
