package com.starbuck.moneytracker.unit.service;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.starbuck.moneytracker.entity.User;
import com.starbuck.moneytracker.entity.Wallet;
import com.starbuck.moneytracker.entity.enums.CurrencyEnum;
import com.starbuck.moneytracker.entity.enums.WalletTypeEnum;
import com.starbuck.moneytracker.exception.EntityNotFoundException;
import com.starbuck.moneytracker.repository.WalletRepository;
import com.starbuck.moneytracker.service.WalletLookupService;
import com.starbuck.moneytracker.util.CurrentUserUtil;

@ExtendWith(MockitoExtension.class)
public class WalletLookupServiceTest {

    @Mock
    private WalletRepository walletRepo;

    @Mock
    private CurrentUserUtil currentUser;

    private WalletLookupService walletLookupService;

    private final User user = new User(1L, "name", "password", "email");

    private final Wallet wallet = new Wallet(1L, "wallet", user, CurrencyEnum.HUF, WalletTypeEnum.DEFAULT);

    @BeforeEach
    void setUp() {
        walletLookupService = new WalletLookupService(walletRepo, currentUser);
        when(currentUser.getUser()).thenReturn(user);
    }

    @Test
    void testGetWalletById() {
        when(walletRepo.getWalletById(1L, 1L)).thenReturn(Optional.of(wallet));

        assertSame(wallet, walletLookupService.getWalletById(1L));
    }

    @Test
    void testGetWalletByIdNotExistingWallet() {
        when(walletRepo.getWalletById(5L, 1L)).thenReturn(Optional.empty());

        assertThrowsExactly(EntityNotFoundException.class, () -> {
            walletLookupService.getWalletById(5L);
        });
    }
}
