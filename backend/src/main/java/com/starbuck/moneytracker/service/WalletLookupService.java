package com.starbuck.moneytracker.service;

import org.springframework.stereotype.Service;

import com.starbuck.moneytracker.entity.Wallet;
import com.starbuck.moneytracker.exception.EntityNotFoundException;
import com.starbuck.moneytracker.repository.WalletRepository;
import com.starbuck.moneytracker.util.CurrentUserUtil;

/**
 * A bejelentkezett user walletjeinek betöltése id alapján. Más service-ekből
 * ezt kell használni a WalletService helyett, így azok nem függenek a wallet
 * use case-ektől (és azok függőségeitől)
 */
@Service
public class WalletLookupService {

    private final WalletRepository walletRepo;
    private final CurrentUserUtil userUtil;

    public WalletLookupService(WalletRepository walletRepo, CurrentUserUtil userUtil) {
        this.walletRepo = walletRepo;
        this.userUtil = userUtil;
    }

    /**
     * Visszaadja a user egy walletjét id alapján
     *
     * @param id
     * @return
     */
    public Wallet getWalletById(long id) {
        return walletRepo
                .getWalletById(id, userUtil.getUser().getId())
                .orElseThrow(() -> new EntityNotFoundException("Wallet not found"));
    }

    /**
     * Visszaadja a user egy walletjét id alapján, és a tranzakció végéig zárolja.
     * Csak @Transactional metóduson belülről hívható.
     *
     * @param id
     * @return
     */
    public Wallet getWalletByIdForUpdate(long id) {
        return walletRepo
                .getWalletByIdForUpdate(id, userUtil.getUser().getId())
                .orElseThrow(() -> new EntityNotFoundException("Wallet not found"));
    }
}
