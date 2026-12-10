package com.starbuck.moneytracker.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.starbuck.moneytracker.commands.BalanceSyncCommand;
import com.starbuck.moneytracker.commands.CreateWalletCommand;
import com.starbuck.moneytracker.commands.UpdateWalletCommand;
import com.starbuck.moneytracker.dto.CategoryResponseDto;
import com.starbuck.moneytracker.dto.RecurringTransactionResponseDto;
import com.starbuck.moneytracker.dto.WalletListResponseDto;
import com.starbuck.moneytracker.entity.Category;
import com.starbuck.moneytracker.entity.RecurringTransaction;
import com.starbuck.moneytracker.entity.RecurringTransactionCategory;
import com.starbuck.moneytracker.entity.Transaction;
import com.starbuck.moneytracker.entity.User;
import com.starbuck.moneytracker.entity.Wallet;
import com.starbuck.moneytracker.entity.enums.CurrencyEnum;
import com.starbuck.moneytracker.entity.enums.GeneralStatusEnum;
import com.starbuck.moneytracker.entity.enums.LangEnum;
import com.starbuck.moneytracker.entity.enums.RecurrenceIntervalEnum;
import com.starbuck.moneytracker.entity.enums.RecurringTransactionStatusEnum;
import com.starbuck.moneytracker.entity.enums.TransactionTypeEnum;
import com.starbuck.moneytracker.entity.enums.WalletTypeEnum;
import com.starbuck.moneytracker.exception.EntityNotFoundException;
import com.starbuck.moneytracker.repository.BalanceSyncRepository;
import com.starbuck.moneytracker.repository.CategoryRepository;
import com.starbuck.moneytracker.repository.RecurringTransactionCategoryRepository;
import com.starbuck.moneytracker.repository.RecurringTransactionRepository;
import com.starbuck.moneytracker.repository.TransactionDetailRepository;
import com.starbuck.moneytracker.repository.TransactionRepository;
import com.starbuck.moneytracker.repository.UserRepository;
import com.starbuck.moneytracker.repository.WalletRepository;
import com.starbuck.moneytracker.service.BalanceSyncService;
import com.starbuck.moneytracker.service.WalletLookupService;
import com.starbuck.moneytracker.service.WalletService;
import com.starbuck.moneytracker.testsupport.MySqlContainerTest;
import com.starbuck.moneytracker.util.CurrentUserUtil;

@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class WalletServiceTest extends MySqlContainerTest {

    @Autowired
    WalletService walletService;

    @Autowired
    WalletLookupService walletLookupService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TransactionRepository transactionRepo;

    @Autowired
    WalletRepository walletRepo;

    @Autowired
    BalanceSyncRepository balanceSyncRepo;

    @Autowired
    BalanceSyncService balanceSyncService;

    @Autowired
    TransactionDetailRepository transactionDetailRepo;

    @Autowired
    RecurringTransactionRepository recurringTransactionRepo;

    @Autowired
    RecurringTransactionCategoryRepository recurringTransactionCategoryRepo;

    @Autowired
    CategoryRepository categoryRepo;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    CurrentUserUtil currentUser;

    /** A sync dátuma (a user mai napja) ebből számolódik, így múltbeli sync is előállítható */
    @MockitoBean
    Clock clock;

    private User user;

    @BeforeAll
    public void setUpBeforeTests() {
        var newUser = new User("walletUser", "password", "wallet@user.com");
        newUser.generateUuid();
        this.user = userRepository.save(newUser);

        LocaleContextHolder.setLocale(Locale.forLanguageTag("hu"));
    }

    @AfterAll
    public void resetAfterTests() {
        this.userRepository.delete(this.user);

        LocaleContextHolder.resetLocaleContext();
    }

    @BeforeEach
    public void setActualUser() {
        Mockito.when(currentUser.getUser()).thenReturn(this.user);
    }

    /**
     * Alapértelmezett tárcát hoz létre
     */
    @Test
    public void testDefaultWalletCreation() {
        // When
        var wallet = walletService.createDefaultWallet(this.user);

        // Then
        assertEquals("Tárca", wallet.getName());
        assertEquals(WalletTypeEnum.DEFAULT, wallet.getType());
        assertEquals(CurrencyEnum.HUF, wallet.getCurrencyCode());
        assertEquals(this.user, wallet.getUser());

        walletRepo.delete(wallet);
    }

    /**
     * Wallet, saját adatokkal
     */
    @Test
    public void testCreateCustomWallet() {
        // Given
        var command = new CreateWalletCommand("customWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);

        // When
        var wallet = walletService.createWallet(command);

        // Then
        assertEquals("customWallet", wallet.getName());
        assertEquals(WalletTypeEnum.SAVINGS, wallet.getType());
        assertEquals(CurrencyEnum.USD, wallet.getCurrencyCode());
        assertEquals(this.user, wallet.getUser());

        walletRepo.delete(wallet);
    }

    @Test
    public void testListWallets() {
        // Given
        // Beloginolt user tárcái
        var command1 = new CreateWalletCommand("UsdWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var wallet1 = walletService.createWallet(command1);
        var command2 = new CreateWalletCommand("HufWallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user);
        var wallet2 = walletService.createWallet(command2);
        var command3 = new CreateWalletCommand("Huf2Wallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user);
        var wallet3 = walletService.createWallet(command3);

        // Másik user tárcája
        var anotherUser = new User("anotherWalletUser", "password", "another-wallet@user.com");
        anotherUser.generateUuid();
        var savedAnotherUser = userRepository.save(anotherUser);
        var wallet4 = walletService.createDefaultWallet(savedAnotherUser);

        var transaction1AfterSave = transactionRepo.save(new Transaction(
                "transaction1", LocalDate.now(), TransactionTypeEnum.INCOME, new BigDecimal(200), wallet2));
        var transaction2AfterSave = transactionRepo.save(new Transaction(
                "transaction2", LocalDate.now(), TransactionTypeEnum.OUTCOME, new BigDecimal(-50), wallet2));
        var transaction3AfterSave = transactionRepo.save(new Transaction(
                "transaction3", LocalDate.now(), TransactionTypeEnum.OUTCOME, new BigDecimal(-50), wallet3));
        // When
        List<WalletListResponseDto> wallets = walletService.listWalletsForUser();

        // Then
        assertEquals(3, wallets.size());

        assertEquals("UsdWallet", wallets.get(0).name());
        assertEquals(CurrencyEnum.USD, wallets.get(0).currencyCode());
        assertEquals(WalletTypeEnum.SAVINGS, wallets.get(0).type());
        assertEquals(new BigDecimal("0.00"), wallets.get(0).sum());
        assertTrue(wallets.get(0).deletable());

        assertEquals("HufWallet", wallets.get(1).name());
        assertEquals(CurrencyEnum.HUF, wallets.get(1).currencyCode());
        assertEquals(WalletTypeEnum.DEFAULT, wallets.get(1).type());
        assertEquals(new BigDecimal("150.00"), wallets.get(1).sum());
        assertTrue(wallets.get(1).deletable());

        assertEquals("Huf2Wallet", wallets.get(2).name());
        assertEquals(CurrencyEnum.HUF, wallets.get(2).currencyCode());
        assertEquals(WalletTypeEnum.DEFAULT, wallets.get(2).type());
        assertEquals(new BigDecimal("-50.00"), wallets.get(2).sum());
        assertTrue(wallets.get(2).deletable());

        transactionRepo.hardDeleteTransaction(transaction1AfterSave.getId());
        transactionRepo.hardDeleteTransaction(transaction2AfterSave.getId());
        transactionRepo.hardDeleteTransaction(transaction3AfterSave.getId());
        walletRepo.delete(wallet1);
        walletRepo.delete(wallet2);
        walletRepo.delete(wallet3);
        walletRepo.delete(wallet4);
        userRepository.delete(savedAnotherUser);
    }

    /**
     * Minden wallet a saját ismétlődő tranzakcióit kapja, a legközelebb esedékes elöl. A leállított
     * is benne van, a törölt nem
     */
    @Test
    public void testListWalletsWithRecurringTransactions() {
        // Given
        var wallet1 = walletService.createWallet(
                new CreateWalletCommand("Wallet1", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));
        var wallet2 = walletService.createWallet(
                new CreateWalletCommand("Wallet2", CurrencyEnum.EUR, WalletTypeEnum.SAVINGS, this.user));
        var walletWithoutRecurring = walletService.createWallet(
                new CreateWalletCommand("Wallet3", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));

        var category = categoryRepo.save(new Category("előfizetés", this.user, LangEnum.HU));
        var netflix = saveRecurringTransaction("Netflix", LocalDate.of(2026, 12, 5), wallet1);
        recurringTransactionCategoryRepo.save(new RecurringTransactionCategory(netflix, category));
        var stoppedSpotify = saveRecurringTransaction("Spotify", LocalDate.of(2026, 11, 20), wallet1);
        stoppedSpotify.setStatus(RecurringTransactionStatusEnum.STOPPED);
        recurringTransactionRepo.save(stoppedSpotify);
        var deleted = saveRecurringTransaction("Törölt", LocalDate.of(2026, 11, 10), wallet1);
        recurringTransactionRepo.delete(deleted);
        saveRecurringTransaction("Albérlet", LocalDate.of(2026, 12, 1), wallet2);

        // When
        List<WalletListResponseDto> wallets = walletService.listWalletsForUser();

        // Then
        assertEquals(3, wallets.size());
        var wallet1Dto = findWallet(wallets, wallet1.getId());
        assertEquals(
                List.of("Spotify", "Netflix"),
                wallet1Dto.recurringTransactions().stream()
                        .map(RecurringTransactionResponseDto::name)
                        .toList());
        assertEquals(
                RecurringTransactionStatusEnum.STOPPED,
                wallet1Dto.recurringTransactions().get(0).status());
        assertEquals(
                List.of(category.getId()),
                wallet1Dto.recurringTransactions().get(1).categories().stream()
                        .map(CategoryResponseDto::id)
                        .toList());

        assertEquals(
                List.of("Albérlet"),
                findWallet(wallets, wallet2.getId()).recurringTransactions().stream()
                        .map(RecurringTransactionResponseDto::name)
                        .toList());
        assertEquals(
                List.of(), findWallet(wallets, walletWithoutRecurring.getId()).recurringTransactions());

        // Cleanup (natív sql, mert a soft delete miatt a repository a törölt ismétlődő tranzakciót nem látja)
        recurringTransactionCategoryRepo.deleteAllInBatch();
        jdbcTemplate.update(
                "DELETE FROM recurring_transaction WHERE wallet_id IN (?, ?)", wallet1.getId(), wallet2.getId());
        categoryRepo.delete(category);
        walletRepo.delete(wallet1);
        walletRepo.delete(wallet2);
        walletRepo.delete(walletWithoutRecurring);
    }

    private RecurringTransaction saveRecurringTransaction(String name, LocalDate nextOccurrenceDate, Wallet wallet) {
        return recurringTransactionRepo.save(new RecurringTransaction(
                name,
                new BigDecimal("-1000"),
                nextOccurrenceDate,
                RecurrenceIntervalEnum.MONTHLY,
                TransactionTypeEnum.OUTCOME,
                wallet));
    }

    private WalletListResponseDto findWallet(List<WalletListResponseDto> wallets, long walletId) {
        return wallets.stream().filter(w -> w.id() == walletId).findFirst().orElseThrow();
    }

    /**
     * A listában az utolsó szinkronizálás dátumaként a wallet létrehozásának dátuma jelenik meg alapértelmezetten
     */
    @Test
    public void testListWalletsLastSyncDate() {
        // Given
        var notSyncedWallet = walletService.createWallet(
                new CreateWalletCommand("NotSyncedWallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));

        // When
        List<WalletListResponseDto> wallets = walletService.listWalletsForUser();

        // Then
        assertEquals(1, wallets.size());

        // A db-ben tárolt létrehozási dátumhoz assertál, nem a LocalDate.now()-hoz,
        // így éjfélkor és eltérő időzónáknál sem bukik el
        var notSyncedCreatedAt =
                walletRepo.findById(notSyncedWallet.getId()).orElseThrow().getCreatedAt();
        assertEquals("NotSyncedWallet", wallets.get(0).name());
        // a createdAt a JVM időzónájában van, a lista napja a user zónájában (itt nincs request -> UTC)
        var expectedDate = LocalDate.ofInstant(
                notSyncedCreatedAt.atZone(ZoneId.systemDefault()).toInstant(), ZoneOffset.UTC);
        assertEquals(expectedDate, wallets.get(0).lastSyncDate());

        walletRepo.delete(notSyncedWallet);
    }

    /**
     * Szinkronizálás után a listában a sync dátuma jelenik meg, nem a wallet
     * létrehozásának dátuma
     */
    @Test
    public void testListWalletsLastSyncDateAfterSync() {
        // Given
        var syncedWallet = walletService.createWallet(
                new CreateWalletCommand("SyncedWallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));
        // Múltbeli "most" a sync idejére, így a sync napja biztosan eltér a létrehozás napjától
        // (a createdAt a valós időt kapja, nem a mockolt Clock-ot)
        var syncInstant = Instant.now().minus(3, ChronoUnit.DAYS);
        Mockito.when(clock.instant()).thenReturn(syncInstant);
        var syncDate = LocalDate.ofInstant(syncInstant, ZoneOffset.UTC);
        // Üres walletnél eltérő egyenleg -> korrekciós tranzakció is létrejön
        balanceSyncService.syncWallet(new BalanceSyncCommand(syncedWallet.getId(), new BigDecimal("100.00")));

        var balanceSync = balanceSyncRepo.findAll().stream()
                .filter(sync -> sync.getWallet().getId().equals(syncedWallet.getId()))
                .findFirst()
                .orElseThrow();
        var syncTransaction = balanceSync.getSyncTransaction();

        try {
            // When
            List<WalletListResponseDto> wallets = walletService.listWalletsForUser();

            // Then
            assertEquals(1, wallets.size());
            assertNotNull(syncTransaction);

            var syncedCreatedAt =
                    walletRepo.findById(syncedWallet.getId()).orElseThrow().getCreatedAt();
            assertEquals("SyncedWallet", wallets.get(0).name());
            assertEquals(syncDate, wallets.get(0).lastSyncDate());
            assertNotEquals(syncedCreatedAt.toLocalDate(), wallets.get(0).lastSyncDate());
        } finally {
            balanceSyncRepo.hardDeleteAllForWallet(syncedWallet.getId());
            transactionDetailRepo.hardDeleteAllByTransactionId(syncTransaction.getId());
            transactionRepo.hardDeleteTransaction(syncTransaction.getId());
            walletRepo.delete(syncedWallet);
        }
    }

    /**
     * A listában az utolsó szinkronizálás dátuma jelenik meg, ha még nem volt,
     * akkor a wallet létrehozásának dátuma
     */
    @Test
    public void testListWalletsIsNotDeletable() {
        // Given
        var notDeletableWallet = walletService.createWallet(
                new CreateWalletCommand("notDeletableWallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));

        // When
        List<WalletListResponseDto> wallets = walletService.listWalletsForUser();

        // Then
        assertEquals(1, wallets.size());

        assertEquals("notDeletableWallet", wallets.get(0).name());
        assertFalse(wallets.get(0).deletable());

        walletRepo.delete(notDeletableWallet);
    }

    /**
     * A user aktív tranzakcióinak összegét adja vissza walletenként, az üres
     * wallet 0-val szerepel
     */
    @Test
    public void testSumAllMoney() {
        // Given
        var hufWallet = walletService.createWallet(
                new CreateWalletCommand("HufWallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));
        var eurWallet = walletService.createWallet(
                new CreateWalletCommand("EurWallet", CurrencyEnum.EUR, WalletTypeEnum.DEFAULT, this.user));
        var emptyWallet = walletService.createWallet(
                new CreateWalletCommand("EmptyWallet", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));

        var income = transactionRepo.save(
                new Transaction("income", LocalDate.now(), TransactionTypeEnum.INCOME, new BigDecimal(500), hufWallet));
        var expense = transactionRepo.save(new Transaction(
                "expense", LocalDate.now(), TransactionTypeEnum.OUTCOME, new BigDecimal(-200), hufWallet));
        var incomeEur = transactionRepo.save(new Transaction(
                "income", LocalDate.now(), TransactionTypeEnum.INCOME, new BigDecimal(1000), eurWallet));

        try {
            // When
            var result = walletService.sumAllMoney();

            // Then
            assertEquals(3, result.size());
            assertEquals(CurrencyEnum.HUF, result.get(0).getCurrencyCode());
            assertEquals(new BigDecimal("300.00"), result.get(0).getTotal());
            assertEquals(CurrencyEnum.EUR, result.get(1).getCurrencyCode());
            assertEquals(new BigDecimal("1000.00"), result.get(1).getTotal());
            assertEquals(CurrencyEnum.HUF, result.get(2).getCurrencyCode());
            assertEquals(new BigDecimal("0.00"), result.get(2).getTotal());
        } finally {
            transactionRepo.hardDeleteTransaction(income.getId());
            transactionRepo.hardDeleteTransaction(expense.getId());
            transactionRepo.hardDeleteTransaction(incomeEur.getId());
            walletRepo.delete(hufWallet);
            walletRepo.delete(eurWallet);
            walletRepo.delete(emptyWallet);
        }
    }

    @Test
    public void updateWallet() {
        // Given
        var createCommand =
                new CreateWalletCommand("customWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var wallet = walletService.createWallet(createCommand);

        var updateCommand = new UpdateWalletCommand("UpdatedCustomWallet", WalletTypeEnum.DEFAULT);

        // When
        walletService.updateWallet(wallet.getId(), updateCommand);

        // Then
        Wallet updatedWallet =
                walletRepo.findById(wallet.getId()).orElseThrow(() -> new EntityNotFoundException("Wallet not found"));

        assertEquals("UpdatedCustomWallet", updatedWallet.getName());
        assertEquals(WalletTypeEnum.DEFAULT, updatedWallet.getType());
        // Ezek nem módosultak
        assertEquals(createCommand.getCurrency(), updatedWallet.getCurrencyCode());
        assertEquals(createCommand.getUser().getId(), updatedWallet.getUser().getId());

        walletRepo.delete(updatedWallet);
    }

    @Test
    public void testGetWalletById() {
        // Given
        var command = new CreateWalletCommand("customWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var wallet = walletService.createWallet(command);

        // When
        var foundWallet = walletLookupService.getWalletById(wallet.getId());

        // Then
        assertEquals(wallet.getId(), foundWallet.getId());
        assertEquals("customWallet", foundWallet.getName());
        assertEquals(this.user.getId(), foundWallet.getUser().getId());

        walletRepo.delete(wallet);
    }

    /**
     * Wallet sikeres törlése
     */
    @Test
    public void testSoftDeleteWallet() {
        // Given
        var command = new CreateWalletCommand("customWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var wallet = walletService.createWallet(command);
        // csak akkor törölhető a wallet, ha nem az az egyetlen
        var commandAnotherWallet =
                new CreateWalletCommand("customWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var walletAnother = walletService.createWallet(commandAnotherWallet);

        // When
        walletService.softDeleteWallet(wallet.getId());

        // Then
        var deletedWallet =
                walletRepo.findById(wallet.getId()).orElseThrow(() -> new EntityNotFoundException("Wallet not found"));
        assertEquals(GeneralStatusEnum.DISABLED, deletedWallet.getStatus());

        assertThrows(EntityNotFoundException.class, () -> {
            walletLookupService.getWalletById(wallet.getId());
        });

        walletRepo.delete(deletedWallet);
        walletRepo.delete(walletAnother);
    }

    /**
     * Wallet törlésekor a hozzá tartozó ismétlődő tranzakciók is törlődnek (soft delete, a
     * leállítottak is), más wallet ismétlődő tranzakciói megmaradnak
     */
    @Test
    public void testSoftDeleteWalletDeletesItsRecurringTransactions() {
        // Given
        var wallet = walletService.createWallet(
                new CreateWalletCommand("ToDelete", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));
        var walletAnother = walletService.createWallet(
                new CreateWalletCommand("Remaining", CurrencyEnum.HUF, WalletTypeEnum.DEFAULT, this.user));

        var active = saveRecurringTransaction("Netflix", LocalDate.of(2026, 12, 5), wallet);
        var stopped = saveRecurringTransaction("Spotify", LocalDate.of(2026, 11, 20), wallet);
        stopped.setStatus(RecurringTransactionStatusEnum.STOPPED);
        recurringTransactionRepo.save(stopped);
        var otherWallets = saveRecurringTransaction("Albérlet", LocalDate.of(2026, 12, 1), walletAnother);

        // When
        walletService.softDeleteWallet(wallet.getId());

        // Then
        // natív sql, mert a soft delete miatt a repository a töröltet nem látja
        assertEquals("DELETED", recurringTransactionStatusInDb(active.getId()));
        assertEquals("DELETED", recurringTransactionStatusInDb(stopped.getId()));
        assertEquals("ACTIVE", recurringTransactionStatusInDb(otherWallets.getId()));
        assertEquals(List.of(), recurringTransactionRepo.findByWalletId(wallet.getId()));

        // Cleanup
        jdbcTemplate.update(
                "DELETE FROM recurring_transaction WHERE wallet_id IN (?, ?)", wallet.getId(), walletAnother.getId());
        walletRepo.delete(walletRepo.findById(wallet.getId()).orElseThrow());
        walletRepo.delete(walletAnother);
    }

    private String recurringTransactionStatusInDb(long recurringTransactionId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM recurring_transaction WHERE id = ?", String.class, recurringTransactionId);
    }

    // HIBÁS ESETEK

    /**
     * Hibát dob, ha nincs beállítva user
     */
    @Test
    public void testUserNullAtDefaultWalletCreation_throwException() {
        assertThrows(IllegalArgumentException.class, () -> {
            walletService.createDefaultWallet(null);
        });
    }

    /**
     * Hibát dob, ha nincs beállítva a parancs
     */
    @Test
    public void testCommandNullAtCreateWallet_throwException() {
        assertThrows(IllegalArgumentException.class, () -> {
            walletService.createWallet(null);
        });
    }

    /**
     * Hibát dob, ha nincs beállítva a parancs
     */
    @Test
    public void testCommandNullAtUpdateWallet_throwException() {
        assertThrows(IllegalArgumentException.class, () -> {
            walletService.updateWallet(user.getId(), null);
        });
    }

    @Test
    public void testWalletNotExist_throwException() {
        // Given
        var anotherUser = new User("anotherWalletUser", "password", "another-wallet@user.com");
        anotherUser.generateUuid();
        var savedAnotherUser = userRepository.save(anotherUser);
        var anotherUserWallet = walletService.createDefaultWallet(savedAnotherUser);

        var updateCommand = new UpdateWalletCommand("UpdatedCustomWallet", WalletTypeEnum.DEFAULT);

        // When
        assertThrows(EntityNotFoundException.class, () -> {
            walletService.updateWallet(anotherUserWallet.getId(), updateCommand);
        });

        // Then
        walletRepo.delete(anotherUserWallet);
        userRepository.delete(savedAnotherUser);
    }

    @Test
    public void testGetWalletById_anotherUsersWallet_throwException() {
        // Given
        var anotherUser = new User("anotherWalletUser", "password", "another-wallet@user.com");
        anotherUser.generateUuid();
        var savedAnotherUser = userRepository.save(anotherUser);
        var anotherUserWallet = walletService.createDefaultWallet(savedAnotherUser);

        // When
        assertThrows(EntityNotFoundException.class, () -> {
            walletLookupService.getWalletById(anotherUserWallet.getId());
        });

        // Then
        walletRepo.delete(anotherUserWallet);
        userRepository.delete(savedAnotherUser);
    }

    /**
     * Más user walletját nem lehet törölni
     */
    @Test
    public void testSoftDeleteWallet_anotherUsersWallet_throwException() {
        // Given
        var anotherUser = new User("anotherWalletUser", "password", "another-wallet@user.com");
        anotherUser.generateUuid();
        var savedAnotherUser = userRepository.save(anotherUser);
        var anotherUserWallet = walletService.createDefaultWallet(savedAnotherUser);

        // When
        assertThrows(EntityNotFoundException.class, () -> {
            walletService.softDeleteWallet(anotherUserWallet.getId());
        });

        // Then
        walletRepo.delete(anotherUserWallet);
        userRepository.delete(savedAnotherUser);
    }

    /**
     * A user utolsó aktív wallet-ját nem lehet törölni
     */
    @Test
    public void testSoftDeleteWallet_lastWallet_throwException() {
        // Given
        var command = new CreateWalletCommand("lastWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var wallet = walletService.createWallet(command);
        var commandDeletedWallet =
                new CreateWalletCommand("lastWallet", CurrencyEnum.USD, WalletTypeEnum.SAVINGS, this.user);
        var walletDeleted = walletService.createWallet(commandDeletedWallet);

        walletService.softDeleteWallet(walletDeleted.getId());

        // When
        assertThrows(IllegalStateException.class, () -> {
            walletService.softDeleteWallet(wallet.getId());
        });

        // Then
        walletRepo.delete(wallet);
        walletRepo.delete(walletDeleted);
    }
}
