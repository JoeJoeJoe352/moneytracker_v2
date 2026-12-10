package com.starbuck.moneytracker.unit.service;

import static com.starbuck.moneytracker.service.TransactionService.HISTORY_PAGESIZE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.convert.ConversionService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.starbuck.moneytracker.commands.TransactionDetailSaveCommand;
import com.starbuck.moneytracker.commands.TransactionSaveCommand;
import com.starbuck.moneytracker.dto.TransactionFilterDto;
import com.starbuck.moneytracker.entity.BalanceSync;
import com.starbuck.moneytracker.entity.Category;
import com.starbuck.moneytracker.entity.RecurringTransaction;
import com.starbuck.moneytracker.entity.Transaction;
import com.starbuck.moneytracker.entity.TransactionDetail;
import com.starbuck.moneytracker.entity.TransactionDetailCategory;
import com.starbuck.moneytracker.entity.User;
import com.starbuck.moneytracker.entity.Wallet;
import com.starbuck.moneytracker.entity.enums.CurrencyEnum;
import com.starbuck.moneytracker.entity.enums.GeneralStatusEnum;
import com.starbuck.moneytracker.entity.enums.LangEnum;
import com.starbuck.moneytracker.entity.enums.RecurrenceIntervalEnum;
import com.starbuck.moneytracker.entity.enums.TransactionSpecialTypeEnum;
import com.starbuck.moneytracker.entity.enums.TransactionTypeEnum;
import com.starbuck.moneytracker.entity.enums.WalletTypeEnum;
import com.starbuck.moneytracker.exception.EntityNotFoundException;
import com.starbuck.moneytracker.repository.BalanceSyncRepository;
import com.starbuck.moneytracker.repository.CategoryRepository;
import com.starbuck.moneytracker.repository.TransactionDetailCategoryRepository;
import com.starbuck.moneytracker.repository.TransactionDetailRepository;
import com.starbuck.moneytracker.repository.TransactionRepository;
import com.starbuck.moneytracker.service.CategoryService;
import com.starbuck.moneytracker.service.TransactionDetailService;
import com.starbuck.moneytracker.service.TransactionService;
import com.starbuck.moneytracker.service.WalletLookupService;
import com.starbuck.moneytracker.testutils.AssertUtil;
import com.starbuck.moneytracker.util.CurrentUserUtil;
import com.starbuck.moneytracker.util.HistoryQueryHelper;
import com.starbuck.moneytracker.util.TransactionDetailFactory;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository transactionRepo;

    @Mock
    private TransactionDetailRepository transactionDetailRepo;

    @Mock
    private TransactionDetailCategoryRepository transactionDetailCategoryRepository;

    @Mock
    private CurrentUserUtil currentUser;

    @Spy
    private TransactionDetailFactory detailFactory = new TransactionDetailFactory();

    @Mock
    private CategoryRepository categoryRepo;

    @Mock
    private ConversionService conversionService;

    @Mock
    private WalletLookupService walletLookupService;

    @Mock
    private BalanceSyncRepository balanceSyncRepo;

    private TransactionService transactionService;

    private AssertUtil assertUtil;

    private Wallet defaultWallet;

    TransactionServiceTest() {
        this.assertUtil = new AssertUtil();
        User user = new User("teszt", "qweqweqwe", "teszt@mail.com");
        this.defaultWallet = new Wallet("Default Wallet", user, CurrencyEnum.HUF, WalletTypeEnum.DEFAULT);
    }

    @BeforeEach
    void setUp() {
        // Valódi TransactionDetailService a mockolt repókkal, így a detail mentést
        // ellenőrző tesztek változatlanul működnek
        var categoryService = new CategoryService(categoryRepo, currentUser, conversionService);
        var transactionDetailService = new TransactionDetailService(
                transactionDetailRepo, categoryService, transactionDetailCategoryRepository, detailFactory);
        transactionService = new TransactionService(
                transactionRepo, transactionDetailService, currentUser, walletLookupService, balanceSyncRepo);
    }

    @BeforeEach
    void createTransactionSaveMock() {
        // ha a save meghívódik, akkor visszaadja a paraméterben kapott tranzakciót +
        // szimuláljuk egy id beírását
        Mockito.lenient().when(transactionRepo.save(any(Transaction.class))).thenAnswer(invocation -> {
            Transaction invocatedTransaction = invocation.getArgument(0);
            if (invocatedTransaction.getId() == null) {
                invocatedTransaction.setId(1L);
            }
            return invocatedTransaction;
        });
        Mockito.lenient().when(currentUser.getUser()).thenReturn(new User(1L, "name", "password", "email"));
        Mockito.lenient()
                .when(walletLookupService.getWalletById(anyLong()))
                .thenReturn(
                        new Wallet("wallet", new User(1L, "name", "password", "email"), null, WalletTypeEnum.DEFAULT));
    }

    /**
     * Teszteli a tranzakciót és egy hozzá tartozó detail elmentését
     */
    @Test
    void createTransaction_savesTransactionAndDetail() {
        // GIVEN - előkészületek
        TransactionDetailSaveCommand detailCommand = new TransactionDetailSaveCommand(
                TransactionDetail.DEFAULT_DETAIL_NAME, new BigDecimal(100), List.of(), TransactionTypeEnum.INCOME);
        TransactionSaveCommand command = new TransactionSaveCommand(
                "simpleTransaction",
                null,
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                List.of(detailCommand),
                List.of(),
                1L);

        ArgumentCaptor<TransactionDetail> captor = ArgumentCaptor.forClass(TransactionDetail.class);

        // WHEN - függvény meghívása
        Transaction result = transactionService.createTransaction(command);

        // THEN
        // a tranzakció maga is elmentődik, nem csak a detailja
        Mockito.verify(transactionRepo).save(result);

        // Az elmentett detail példányt csak így tudjuk megszerezni
        Mockito.verify(transactionDetailRepo).save(captor.capture());

        assertUtil.assertTransaction(
                result, "simpleTransaction", LocalDate.now(), new BigDecimal("100.00"), TransactionTypeEnum.INCOME);
        assertUtil.assertDetail(
                captor.getValue(), TransactionDetail.DEFAULT_DETAIL_NAME, new BigDecimal("100.00"), null, null, result);
    }

    /**
     * Teszteli egy tranzakció és több detail elmentését
     */
    @Test
    void createTransaction_savesTransactionAndMultipleDetail() {
        // GIVEN
        TransactionDetailSaveCommand detail =
                new TransactionDetailSaveCommand("detail1", new BigDecimal(100), List.of(), TransactionTypeEnum.INCOME);
        TransactionDetailSaveCommand detail2 =
                new TransactionDetailSaveCommand("detail2", new BigDecimal(200), List.of(), TransactionTypeEnum.INCOME);
        TransactionSaveCommand command = new TransactionSaveCommand(
                "multipleDetailedTransaction",
                null,
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                List.of(detail, detail2),
                List.of(),
                1L);

        ArgumentCaptor<TransactionDetail> captor = ArgumentCaptor.forClass(TransactionDetail.class);

        // WHEN
        Transaction result = transactionService.createTransaction(command);

        // THEN
        // tranzakció és a két detail is el lett mentve
        assertUtil.assertTransaction(
                result,
                "multipleDetailedTransaction",
                LocalDate.now(),
                new BigDecimal("300.00"),
                TransactionTypeEnum.INCOME);

        Mockito.verify(transactionDetailRepo, times(2)).save(captor.capture());

        var details = captor.getAllValues();

        assertUtil.assertDetail(details.get(0), "detail1", new BigDecimal("100.00"), null, null, result);
        assertUtil.assertDetail(details.get(1), "detail2", new BigDecimal("200.00"), null, null, result);
    }

    /**
     * Ha nincs egy detail sem megadva, alapértelmezett nevű detailt hoz létre
     * a tranzakció összegével
     */
    @Test
    void createTransaction_withNoDetails_createsDefaultDetail() {
        TransactionSaveCommand command = new TransactionSaveCommand(
                "noDetailTransaction",
                new BigDecimal("300.00"),
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                List.of(),
                List.of(),
                1L);

        ArgumentCaptor<TransactionDetail> captor = ArgumentCaptor.forClass(TransactionDetail.class);

        Transaction result = transactionService.createTransaction(command);

        assertUtil.assertTransaction(
                result, "noDetailTransaction", LocalDate.now(), new BigDecimal("300.00"), TransactionTypeEnum.INCOME);

        Mockito.verify(transactionDetailRepo).save(captor.capture());
        var detail = captor.getValue();
        assertEquals(TransactionDetail.DEFAULT_DETAIL_NAME, detail.getName());
        assertEquals(result, detail.getTransaction());
        assertEquals(new BigDecimal("300.00"), detail.getPrice());
    }

    /**
     * Ha egy detail neve üres, a command létrehozásakor hibát dob
     */
    @Test
    void createTransaction_throwsWhenDetailHasNoName() {
        assertThrows(IllegalArgumentException.class, () -> {
            new TransactionDetailSaveCommand("", new BigDecimal(100), List.of(), TransactionTypeEnum.INCOME);
        });
    }

    /**
     * Tranzakció frissítése, ha több tranzakciótétel van.
     */
    @Test
    void testUpdateTransaction() {
        // GIVEN
        // Ezeket úgy kezeljük, mintha már a db-ben lennének
        User userInDB = new User(1l, "alma", "pass", "email");
        Transaction transactionInDB = new Transaction(
                1l,
                "teszt",
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                new BigDecimal(100),
                GeneralStatusEnum.ACTIVE,
                this.defaultWallet);
        TransactionDetail detailInDB =
                new TransactionDetail(1l, "detail1", new BigDecimal(100), null, null, transactionInDB);
        transactionInDB.setTransactionDetails(List.of(detailInDB));

        // Ezek lesznek azok, amikkel módosítjuk az adatokat
        TransactionDetailSaveCommand updatedDetailCommand = new TransactionDetailSaveCommand(
                "updatedDetail", new BigDecimal(-200), List.of(), TransactionTypeEnum.OUTCOME);
        TransactionDetailSaveCommand updatedDetailCommand2 = new TransactionDetailSaveCommand(
                "updatedDetail2", new BigDecimal(-300), List.of(), TransactionTypeEnum.OUTCOME);
        TransactionSaveCommand updateCommand = new TransactionSaveCommand(
                "updated",
                null,
                LocalDate.of(2023, 1, 1),
                TransactionTypeEnum.OUTCOME,
                List.of(updatedDetailCommand, updatedDetailCommand2),
                List.of(),
                1L);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.of(transactionInDB));

        ArgumentCaptor<Transaction> captorTransaction = ArgumentCaptor.forClass(Transaction.class);
        ArgumentCaptor<TransactionDetail> captorDetail = ArgumentCaptor.forClass(TransactionDetail.class);

        // WHEN
        transactionService.updateTransaction(1l, updateCommand);

        // THEN - az új beállított értékeket menti el
        Mockito.verify(transactionRepo).save(captorTransaction.capture());
        Transaction savedTransaction = captorTransaction.getValue();
        assertUtil.assertTransaction(
                savedTransaction,
                "updated",
                LocalDate.of(2023, 1, 1),
                new BigDecimal("-500.00"),
                TransactionTypeEnum.OUTCOME);

        // törli az eddigi detailokat és elmenti az újakat
        Mockito.verify(transactionDetailRepo).deleteAll(List.of(detailInDB));
        Mockito.verify(transactionDetailRepo, times(2)).save(captorDetail.capture());

        var details = captorDetail.getAllValues();
        assertUtil.assertDetail(
                details.get(0), "updatedDetail", new BigDecimal("-200.00"), null, null, savedTransaction);
        assertUtil.assertDetail(
                details.get(1), "updatedDetail2", new BigDecimal("-300.00"), null, null, savedTransaction);
    }

    /**
     * Tranzakció mentése, weight + unitprice-os detail-al
     */
    @Test
    void testCreateTransactionWithWeightAndUnitPrice() {
        // GIVEN
        TransactionDetailSaveCommand detail1 = new TransactionDetailSaveCommand(
                "WeightesDetail", new BigDecimal("0.5"), new BigDecimal("300"), List.of());
        TransactionDetailSaveCommand detail2 = new TransactionDetailSaveCommand(
                "Simadetail", new BigDecimal("200"), List.of(), TransactionTypeEnum.INCOME);
        TransactionSaveCommand createCommand = new TransactionSaveCommand(
                "multipleDetailedTransactionWithWeightAndUnitPrice",
                null,
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                List.of(detail1, detail2),
                List.of(),
                1L);

        ArgumentCaptor<TransactionDetail> captor = ArgumentCaptor.forClass(TransactionDetail.class);

        // WHEN
        var result = transactionService.createTransaction(createCommand);

        // THEN
        // Tranzakció elmentve és helyesek az adatai
        assertUtil.assertTransaction(
                result,
                "multipleDetailedTransactionWithWeightAndUnitPrice",
                LocalDate.now(),
                new BigDecimal("350.00"),
                TransactionTypeEnum.INCOME);

        // detailok elmentve és helyesek az adatai
        Mockito.verify(transactionDetailRepo, times(2)).save(captor.capture());
        var details = captor.getAllValues();

        assertUtil.assertDetail(
                details.get(0),
                "WeightesDetail",
                new BigDecimal("150.00"),
                new BigDecimal("0.5"),
                new BigDecimal("300"),
                result);
        assertUtil.assertDetail(details.get(1), "Simadetail", new BigDecimal("200.00"), null, null, result);
    }

    @Test
    void testUpdateTransactionWithWeightAndUnitPrice() {
        // GIVEN
        // "Db-ben" lévő dolgok
        User userInDB = new User(1l, "alma", "pass", "email");

        Transaction transactionInDB = new Transaction();
        transactionInDB.setName("multipleDetailedTransactionWithWeightAndUnitPrice");
        transactionInDB.setTransactionDate(LocalDate.now());
        transactionInDB.setTransactionType(TransactionTypeEnum.INCOME);

        TransactionDetail detail1inDb =
                new TransactionDetail("WeightesDetail1", new BigDecimal("0.5"), new BigDecimal(300));
        TransactionDetail detail2inDb = new TransactionDetail("Simadetail1", new BigDecimal(200));
        transactionInDB.setTransactionDetails(List.of(detail1inDb, detail2inDb));

        // updatelő dolgok
        // weightesből sima priceos, priceosból weightes tranzakciót csinálunk
        TransactionDetailSaveCommand updatedDetail = new TransactionDetailSaveCommand(
                "simadetail1", new BigDecimal(-200), List.of(), TransactionTypeEnum.OUTCOME);
        TransactionDetailSaveCommand updatedDetail2 = new TransactionDetailSaveCommand(
                "weightresDetail2", new BigDecimal("0.7"), new BigDecimal("300"), List.of());
        TransactionSaveCommand updatedTransaction = new TransactionSaveCommand(
                "updated",
                null,
                LocalDate.of(2023, 1, 1),
                TransactionTypeEnum.OUTCOME,
                List.of(updatedDetail, updatedDetail2),
                List.of(),
                1L);

        ArgumentCaptor<Transaction> captorTransaction = ArgumentCaptor.forClass(Transaction.class);
        ArgumentCaptor<TransactionDetail> captorDetails = ArgumentCaptor.forClass(TransactionDetail.class);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.of(transactionInDB));

        // WHEN
        transactionService.updateTransaction(1l, updatedTransaction);

        // THEN
        // Tranzakció elmentve és helyesek az adatai
        Mockito.verify(transactionRepo).save(captorTransaction.capture());
        var transaction = captorTransaction.getValue();
        this.assertUtil.assertTransaction(
                transaction,
                "updated",
                LocalDate.of(2023, 1, 1),
                new BigDecimal("-410.00"),
                TransactionTypeEnum.OUTCOME);

        // detailok elmentve és helyesek az adatai
        Mockito.verify(transactionDetailRepo, times(2)).save(captorDetails.capture());
        var details = captorDetails.getAllValues();
        assertUtil.assertDetail(details.get(0), "simadetail1", new BigDecimal("-200.00"), null, null, transaction);
        assertUtil.assertDetail(
                details.get(1),
                "weightresDetail2",
                new BigDecimal("-210.00"),
                new BigDecimal("0.7"),
                new BigDecimal("300"),
                transaction);
    }

    /**
     * Ha a detailhez kategória kapcsolat is meg van adva, azt is elmenti a
     * createTransaction
     */
    @Test
    void createTransaction_savesCategoryLinksForDetail() {
        // GIVEN
        TransactionDetailSaveCommand detail = new TransactionDetailSaveCommand(
                "detailWithCategory", new BigDecimal(100), List.of(5L), TransactionTypeEnum.INCOME);
        TransactionSaveCommand command = new TransactionSaveCommand(
                "categorizedTransaction",
                null,
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                List.of(detail),
                List.of(),
                1L);
        User userInDB = new User(1l, "alma", "pass", "email");
        Mockito.when(currentUser.getUser()).thenReturn(userInDB);

        Mockito.when(categoryRepo.findAllByIdsForUser(List.of(5L), 1L))
                .thenReturn(List.of(new Category(5L, "teszt", userInDB, LangEnum.HU)));

        // WHEN
        transactionService.createTransaction(command);

        // THEN
        ArgumentCaptor<TransactionDetailCategory> captor = ArgumentCaptor.forClass(TransactionDetailCategory.class);
        Mockito.verify(transactionDetailCategoryRepository).save(captor.capture());
        assertEquals(5L, captor.getValue().getCategory().getId());
    }

    /**
     * Income tranzakciónál negatív/nulla összegű detail hibát dob
     */
    @Test
    void createTransaction_throwsWhenIncomeDetailPriceNotPositive() {
        assertThrows(IllegalArgumentException.class, () -> {
            new TransactionDetailSaveCommand(
                    TransactionDetail.DEFAULT_DETAIL_NAME, new BigDecimal(-50), List.of(), TransactionTypeEnum.INCOME);
        });
    }

    /**
     * Outcome tranzakciónál pozitív/nulla összegű detail hibát dob
     */
    @Test
    void createTransaction_throwsWhenOutcomeDetailPriceNotNegative() {
        assertThrows(IllegalArgumentException.class, () -> {
            new TransactionDetailSaveCommand(
                    TransactionDetail.DEFAULT_DETAIL_NAME, new BigDecimal(50), List.of(), TransactionTypeEnum.OUTCOME);
        });
    }

    /**
     * Ha se weight, se unitPrice nincs megadva, hibát dob
     */
    @Test
    void createTransaction_throwsWhenOnlyWeightIsSetWithoutUnitPrice() {
        assertThrows(IllegalArgumentException.class, () -> {
            new TransactionDetailSaveCommand("badDetail", new BigDecimal("0.5"), null, List.of());
        });
    }

    /**
     * Frissítéskor hibát dob a command létrehozásakor, ha nincs egy detail sem
     * megadva
     */
    @Test
    void updateTransaction_throwsWhenNoDetailsProvided() {
        assertThrows(IllegalArgumentException.class, () -> {
            new TransactionSaveCommand(
                    "teszt", null, LocalDate.now(), TransactionTypeEnum.INCOME, List.of(), List.of(), 1L);
        });
    }

    /**
     * Ha a tranzakció nem található (más useré, vagy nem létezik), hibát dob
     */
    @Test
    void updateTransaction_throwsWhenTransactionNotFoundForUser() {
        User userInDB = new User(1l, "alma", "pass", "email");
        TransactionDetailSaveCommand updatedDetail =
                new TransactionDetailSaveCommand("detail", new BigDecimal(100), List.of(), TransactionTypeEnum.INCOME);
        TransactionSaveCommand updateCommand = new TransactionSaveCommand(
                "updated", null, LocalDate.now(), TransactionTypeEnum.INCOME, List.of(updatedDetail), List.of(), 1L);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> {
            transactionService.updateTransaction(1l, updateCommand);
        });
    }

    /**
     * Visszaadja az adott id-jú tranzakciót, ha a userhez tartozik
     */
    @Test
    void getTransactionByIdForActualUser_returnsTransactionWhenFound() {
        User userInDB = new User(1l, "alma", "pass", "email");
        Transaction transactionInDB = new Transaction(
                1l,
                "teszt",
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                new BigDecimal(100),
                GeneralStatusEnum.ACTIVE,
                this.defaultWallet);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(1l, 1l)).thenReturn(Optional.of(transactionInDB));

        Transaction result = transactionService.getTransactionByIdForActualUser(1l);

        assertEquals(transactionInDB, result);
    }

    /**
     * Hibát dob, ha nem található a tranzakció a userhez
     */
    @Test
    void getTransactionByIdForActualUser_throwsWhenNotFound() {
        User userInDB = new User(1l, "alma", "pass", "email");

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(1l, 1l)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> {
            transactionService.getTransactionByIdForActualUser(1l);
        });
    }

    /**
     * Az utolsó 5 tranzakciót kéri le, szűrés nélkül
     */
    @Test
    void getLastTransactions_queriesWithLimitOfFiveAndNoFilter() {
        User userInDB = new User(1l, "alma", "pass", "email");
        Transaction transactionInDB = new Transaction(
                1l,
                "teszt",
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                new BigDecimal(100),
                GeneralStatusEnum.ACTIVE,
                this.defaultWallet);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.findAllForUser(Mockito.eq(1l), any(HistoryQueryHelper.class)))
                .thenReturn(new PageImpl<>(List.of(transactionInDB)));

        List<Transaction> result = transactionService.getLastTransactions();

        ArgumentCaptor<HistoryQueryHelper> captor = ArgumentCaptor.forClass(HistoryQueryHelper.class);
        Mockito.verify(transactionRepo).findAllForUser(Mockito.eq(1l), captor.capture());

        assertEquals(List.of(transactionInDB), result);
        assertEquals(5, captor.getValue().limit());
    }

    /**
     * A tranzakciók oldalhoz 15-ös limittel, a kapott oldalszámmal és szűréssel
     * kéri le az adatokat
     */
    @Test
    void getHistoryPageData_queriesWithLimitOfFifteenAndGivenFilter() {
        User userInDB = new User(1l, "alma", "pass", "email");
        Transaction transactionInDB = new Transaction(
                1l,
                "teszt",
                LocalDate.now(),
                TransactionTypeEnum.INCOME,
                new BigDecimal(100),
                GeneralStatusEnum.ACTIVE,
                this.defaultWallet);
        TransactionFilterDto filter = new TransactionFilterDto("teszt", null, null, null);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.findAllForUser(Mockito.eq(1l), any(HistoryQueryHelper.class)))
                .thenReturn(new PageImpl<>(List.of(transactionInDB)));

        Page<Transaction> result = transactionService.getHistoryPageData(filter, 2);

        ArgumentCaptor<HistoryQueryHelper> captor = ArgumentCaptor.forClass(HistoryQueryHelper.class);
        Mockito.verify(transactionRepo).findAllForUser(Mockito.eq(1l), captor.capture());

        assertEquals(List.of(transactionInDB), result.getContent());
        assertEquals(HISTORY_PAGESIZE, captor.getValue().limit());
        assertEquals(2, captor.getValue().pageNumber());
        assertNotNull(captor.getValue().spec());
    }

    /**
     * A bejelentkezett user tranzakcióit kéri le, és a repository által adott
     * oldalt (az összes darabszámmal együtt) változtatás nélkül adja vissza
     */
    @Test
    void getHistoryPageData_returnsPageOfCurrentUserWithTotalCount() {
        User userInDB = new User(7l, "alma", "pass", "email");
        Page<Transaction> pageInDB = new PageImpl<>(List.of(), PageRequest.of(1, 15), 20);

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.findAllForUser(Mockito.eq(7l), any(HistoryQueryHelper.class)))
                .thenReturn(pageInDB);

        Page<Transaction> result =
                transactionService.getHistoryPageData(new TransactionFilterDto(null, null, null, null), 1);

        Mockito.verify(transactionRepo).findAllForUser(Mockito.eq(7l), any(HistoryQueryHelper.class));
        assertEquals(20, result.getTotalElements());
        assertEquals(15, result.getSize());
    }

    /**
     * Az utolsó tranzakciók lekérése mindig az első oldalt kéri le
     */
    @Test
    void getLastTransactions_queriesFirstPage() {
        Mockito.when(transactionRepo.findAllForUser(Mockito.eq(1l), any(HistoryQueryHelper.class)))
                .thenReturn(Page.empty());

        transactionService.getLastTransactions();

        ArgumentCaptor<HistoryQueryHelper> captor = ArgumentCaptor.forClass(HistoryQueryHelper.class);
        Mockito.verify(transactionRepo).findAllForUser(Mockito.eq(1l), captor.capture());

        assertEquals(0, captor.getValue().pageNumber());
        assertNull(captor.getValue().spec());
    }

    /**
     * Negatív oldalszámnál hibát dob, és nem kérdez le az adatbázisból
     */
    @Test
    void getHistoryPageData_throwsWhenPageNumberIsNegative() {
        TransactionFilterDto filter = new TransactionFilterDto(null, null, null, null);

        assertThrows(IllegalArgumentException.class, () -> {
            transactionService.getHistoryPageData(filter, -1);
        });

        Mockito.verify(transactionRepo, Mockito.never()).findAllForUser(anyLong(), any(HistoryQueryHelper.class));
    }

    /**
     * Törlésnél hibát dob, ha a tranzakció nem található/nem a userhez tartozik
     */
    @Test
    void deleteTransaction_throwsWhenTransactionNotFound() {
        User userInDB = new User(1l, "alma", "pass", "email");

        Mockito.when(currentUser.getUser()).thenReturn(userInDB);
        Mockito.when(transactionRepo.findById(1l)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> {
            transactionService.deleteTransaction(1l);
        });

        Mockito.verify(transactionRepo, Mockito.never()).delete(any(Transaction.class));
    }

    /**
     * Sima (nem sync) tranzakció törlésénél nem nyúl a sync bejegyzésekhez
     */
    @Test
    void deleteTransaction_deletesNormalTransactionWithoutTouchingBalanceSync() {
        Transaction transaction = createTransactionForUser1(5L);
        Mockito.when(transactionRepo.findById(5L)).thenReturn(Optional.of(transaction));

        transactionService.deleteTransaction(5L);

        Mockito.verify(transactionRepo).delete(transaction);
        Mockito.verifyNoInteractions(balanceSyncRepo);
    }

    /**
     * Sync tranzakció törlésénél a hozzá tartozó BalanceSync is törlődik
     */
    @Test
    void deleteTransaction_deletesBalanceSyncOfSyncTransaction() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.SYNC);
        BalanceSync balanceSync = new BalanceSync(
                Instant.parse("2026-10-01T10:00:00Z"), transaction.getWallet(), new BigDecimal("50.00"));
        Mockito.when(transactionRepo.findById(5L)).thenReturn(Optional.of(transaction));
        Mockito.when(balanceSyncRepo.findBySyncTransactionId(5L)).thenReturn(Optional.of(balanceSync));

        transactionService.deleteTransaction(5L);

        Mockito.verify(balanceSyncRepo).delete(balanceSync);
        Mockito.verify(transactionRepo).delete(transaction);
    }

    /**
     * Ha egy sync tranzakcióhoz nincs BalanceSync, az adatintegritási hiba:
     * IllegalStateException-t dob, és semmi nem törlődik
     */
    @Test
    void deleteTransaction_throwsWhenSyncTransactionHasNoBalanceSync() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.SYNC);
        Mockito.when(transactionRepo.findById(5L)).thenReturn(Optional.of(transaction));
        Mockito.when(balanceSyncRepo.findBySyncTransactionId(5L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () -> {
            transactionService.deleteTransaction(5L);
        });

        Mockito.verify(balanceSyncRepo, Mockito.never()).delete(any(BalanceSync.class));
        Mockito.verify(transactionRepo, Mockito.never()).delete(any(Transaction.class));
    }

    /**
     * Szinkronizációs tranzakció szerkesztésekor a special type megmarad, ha a
     * wallet nem változik
     */
    @Test
    void updateTransaction_keepsSpecialTypeOfSyncTransaction() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.SYNC);
        transaction.getWallet().setId(3L);
        transaction.setTransactionDetails(List.of());
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.of(transaction));

        TransactionSaveCommand updateCommand = new TransactionSaveCommand(
                "renamed",
                new BigDecimal("-20.00"),
                LocalDate.now(),
                TransactionTypeEnum.OUTCOME,
                List.of(),
                List.of(),
                3L);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);

        transactionService.updateTransaction(5L, updateCommand);

        Mockito.verify(transactionRepo).save(captor.capture());
        assertEquals("renamed", captor.getValue().getName());
        assertEquals(TransactionSpecialTypeEnum.SYNC, captor.getValue().getSpecialType());
    }

    /**
     * Szinkronizációs tranzakciót nem lehet másik walletbe áthelyezni, mert a
     * BalanceSync az eredeti wallethez tartozik
     */
    @Test
    void updateTransaction_throwsWhenSyncTransactionWalletChanged() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.SYNC);
        transaction.getWallet().setId(3L);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.of(transaction));

        TransactionSaveCommand updateCommand = new TransactionSaveCommand(
                "moved",
                new BigDecimal("-10.00"),
                LocalDate.now(),
                TransactionTypeEnum.OUTCOME,
                List.of(),
                List.of(),
                4L);

        assertThrows(IllegalArgumentException.class, () -> {
            transactionService.updateTransaction(5L, updateCommand);
        });

        Mockito.verify(transactionRepo, Mockito.never()).save(any(Transaction.class));
        assertEquals(3L, transaction.getWallet().getId());
    }

    /**
     * Ismétlődő tranzakciót nem lehet másik walletbe áthelyezni, mert az eredeti
     * wallethez tartozik
     */
    @Test
    void updateTransaction_throwsWhenRecurringTransactionWalletChanged() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.RECURRING);
        transaction.getWallet().setId(3L);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.of(transaction));

        TransactionSaveCommand updateCommand = new TransactionSaveCommand(
                "moved",
                new BigDecimal("-10.00"),
                LocalDate.now(),
                TransactionTypeEnum.OUTCOME,
                List.of(),
                List.of(),
                4L);

        assertThrows(IllegalArgumentException.class, () -> {
            transactionService.updateTransaction(5L, updateCommand);
        });

        Mockito.verify(transactionRepo, Mockito.never()).save(any(Transaction.class));
        assertEquals(3L, transaction.getWallet().getId());
    }

    /**
     * Sima tranzakció létrehozásakor nincs special type
     */
    @Test
    void createTransaction_savesWithoutSpecialTypeByDefault() {
        Transaction result = transactionService.createTransaction(createSimpleSaveCommand());

        assertNull(result.getSpecialType());
    }

    /**
     * A command special type-ja létrehozáskor átkerül a tranzakcióba
     */
    @Test
    void createTransaction_savesSpecialTypeFromCommand() {
        TransactionSaveCommand command = createSimpleSaveCommand().setSyncSpecialType();

        Transaction result = transactionService.createTransaction(command);

        assertEquals(TransactionSpecialTypeEnum.SYNC, result.getSpecialType());
    }

    /**
     * TRANSFER típusú tranzakció nem hozható létre a sima létrehozással, és semmi
     * nem mentődik
     */
    @Test
    void createTransaction_throwsForTransferCommand() {
        TransactionSaveCommand command = createSimpleSaveCommand();
        // a command-on nincs publikus mód TRANSFER beállítására, ez fejlesztői hibát
        // szimulál
        ReflectionTestUtils.setField(command, "specialType", TransactionSpecialTypeEnum.TRANSFER);

        assertThrows(UnsupportedOperationException.class, () -> {
            transactionService.createTransaction(command);
        });

        Mockito.verify(transactionRepo, Mockito.never()).save(any(Transaction.class));
        Mockito.verifyNoInteractions(transactionDetailRepo);
    }

    /**
     * Ismétlődő tranzakcióból generált tranzakció RECURRING special type-ot kap
     */
    @Test
    void createTransactionFromRecurringTransaction_savesRecurringSpecialType() {
        RecurringTransaction recurringTransaction = new RecurringTransaction(
                "Spotify",
                new BigDecimal("-10.00"),
                LocalDate.of(2026, 10, 1),
                RecurrenceIntervalEnum.MONTHLY,
                TransactionTypeEnum.OUTCOME,
                defaultWallet);
        TransactionSaveCommand command = createSimpleSaveCommand().setRecurringSpecialType();

        Transaction result =
                transactionService.createTransactionFromRecurringTransaction(command, recurringTransaction);

        assertEquals(TransactionSpecialTypeEnum.RECURRING, result.getSpecialType());
        assertEquals(recurringTransaction, result.getRecurringTransaction());
    }

    /**
     * TRANSFER típusú tranzakció nem módosítható a sima módosítással, és semmi nem
     * változik
     */
    @Test
    void updateTransaction_throwsForTransferTransaction() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.TRANSFER);
        Mockito.when(transactionRepo.getTransactionByIdWithDetails(anyLong(), anyLong()))
                .thenReturn(Optional.of(transaction));

        TransactionSaveCommand updateCommand = createSimpleSaveCommand();

        assertThrows(IllegalArgumentException.class, () -> {
            transactionService.updateTransaction(5L, updateCommand);
        });

        Mockito.verify(transactionRepo, Mockito.never()).save(any(Transaction.class));
        Mockito.verifyNoInteractions(transactionDetailRepo);
        assertEquals("teszt", transaction.getName());
    }

    /**
     * TRANSFER típusú tranzakció nem törölhető a sima törléssel
     */
    @Test
    void deleteTransaction_throwsForTransferTransaction() {
        Transaction transaction = createTransactionForUser1(5L, TransactionSpecialTypeEnum.TRANSFER);
        Mockito.when(transactionRepo.findById(5L)).thenReturn(Optional.of(transaction));

        assertThrows(IllegalArgumentException.class, () -> {
            transactionService.deleteTransaction(5L);
        });

        Mockito.verify(transactionRepo, Mockito.never()).delete(any(Transaction.class));
        Mockito.verifyNoInteractions(balanceSyncRepo);
    }

    private TransactionSaveCommand createSimpleSaveCommand() {
        return new TransactionSaveCommand(
                "simpleTransaction",
                new BigDecimal("-10.00"),
                LocalDate.now(),
                TransactionTypeEnum.OUTCOME,
                List.of(),
                List.of(),
                1L);
    }

    private Transaction createTransactionForUser1(Long id) {
        return createTransactionForUser1(id, null);
    }

    private Transaction createTransactionForUser1(Long id, TransactionSpecialTypeEnum specialType) {
        Wallet wallet = new Wallet(
                "wallet", new User(1L, "name", "password", "email"), CurrencyEnum.HUF, WalletTypeEnum.DEFAULT);
        return new Transaction(
                id,
                "teszt",
                LocalDate.now(),
                TransactionTypeEnum.OUTCOME,
                specialType,
                new BigDecimal("-10.00"),
                GeneralStatusEnum.ACTIVE,
                wallet);
    }
}
