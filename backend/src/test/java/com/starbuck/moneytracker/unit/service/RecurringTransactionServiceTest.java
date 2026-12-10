package com.starbuck.moneytracker.unit.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.convert.ConversionService;

import com.starbuck.moneytracker.commands.RecurringTransactionSaveCommand;
import com.starbuck.moneytracker.commands.TransactionSaveCommand;
import com.starbuck.moneytracker.entity.Category;
import com.starbuck.moneytracker.entity.RecurringTransaction;
import com.starbuck.moneytracker.entity.RecurringTransactionCategory;
import com.starbuck.moneytracker.entity.User;
import com.starbuck.moneytracker.entity.Wallet;
import com.starbuck.moneytracker.entity.enums.CurrencyEnum;
import com.starbuck.moneytracker.entity.enums.RecurrenceIntervalEnum;
import com.starbuck.moneytracker.entity.enums.RecurringTransactionStatusEnum;
import com.starbuck.moneytracker.entity.enums.TransactionTypeEnum;
import com.starbuck.moneytracker.entity.enums.WalletTypeEnum;
import com.starbuck.moneytracker.exception.EntityNotFoundException;
import com.starbuck.moneytracker.repository.CategoryRepository;
import com.starbuck.moneytracker.repository.RecurringTransactionCategoryRepository;
import com.starbuck.moneytracker.repository.RecurringTransactionRepository;
import com.starbuck.moneytracker.service.CategoryService;
import com.starbuck.moneytracker.service.RecurringTransactionService;
import com.starbuck.moneytracker.service.TransactionService;
import com.starbuck.moneytracker.service.WalletLookupService;
import com.starbuck.moneytracker.util.CurrentUserUtil;
import com.starbuck.moneytracker.util.TransactionFactory;

@ExtendWith(MockitoExtension.class)
public class RecurringTransactionServiceTest {

    private static final LocalDate START_DATE = LocalDate.of(2026, 11, 1);

    @Mock
    private RecurringTransactionRepository recurringTransactionRepo;

    @Mock
    private RecurringTransactionCategoryRepository recurringTransactionCategoryRepo;

    @Mock
    private CategoryRepository categoryRepo;

    @Mock
    private ConversionService conversionService;

    @Mock
    private WalletLookupService walletLookupService;

    @Mock
    private CurrentUserUtil currentUser;

    @Mock
    private TransactionService transactionService;

    @Mock
    private TransactionFactory transactionFactory;

    private RecurringTransactionService service;

    private final User user = new User(1L, "name", "password", "email");

    private final Wallet wallet = new Wallet(1L, "wallet", user, CurrencyEnum.HUF, WalletTypeEnum.DEFAULT);

    private final Wallet otherWallet = new Wallet(2L, "other", user, CurrencyEnum.EUR, WalletTypeEnum.SAVINGS);

    @BeforeEach
    void setUp() {
        // Valódi CategoryService a mockolt repóval, így a kategória ellenőrzés is tesztelve van
        var categoryService = new CategoryService(categoryRepo, currentUser, conversionService);
        service = new RecurringTransactionService(
                recurringTransactionRepo,
                recurringTransactionCategoryRepo,
                categoryService,
                walletLookupService,
                currentUser,
                transactionService,
                transactionFactory);
        // nem minden ág kérdezi le a usert (pl. kategória nélküli létrehozás)
        lenient().when(currentUser.getUser()).thenReturn(user);
    }

    @Test
    void testCreateRecurringTransaction() {
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.save(any(RecurringTransaction.class))).thenAnswer(i -> i.getArgument(0));

        var result = service.createRecurringTransaction(command(START_DATE, List.of(), 1L));

        var captor = ArgumentCaptor.forClass(RecurringTransaction.class);
        verify(recurringTransactionRepo).save(captor.capture());
        var saved = captor.getValue();
        assertSame(saved, result);
        assertEquals("Netflix", saved.getName());
        assertEquals(new BigDecimal("-4500"), saved.getPriceSum());
        assertEquals(START_DATE, saved.getStartDate());
        assertEquals(START_DATE, saved.getNextOccurrenceDate());
        assertEquals(RecurrenceIntervalEnum.MONTHLY, saved.getRecurrenceInterval());
        assertEquals(TransactionTypeEnum.OUTCOME, saved.getTransactionType());
        assertEquals(RecurringTransactionStatusEnum.ACTIVE, saved.getStatus());
        assertSame(wallet, saved.getWallet());
    }

    @Test
    void testCreateRecurringTransactionWithoutCategories() {
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.save(any(RecurringTransaction.class))).thenAnswer(i -> i.getArgument(0));

        service.createRecurringTransaction(command(START_DATE, List.of(), 1L));

        verify(categoryRepo, never()).findAllByIdsForUser(anyList(), anyLong());
        verify(recurringTransactionCategoryRepo, never()).save(any());
    }

    @Test
    void testCreateRecurringTransactionWithCategories() {
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.save(any(RecurringTransaction.class))).thenAnswer(i -> i.getArgument(0));
        when(categoryRepo.findAllByIdsForUser(List.of(10L, 11L), 1L)).thenReturn(List.of(category(10L), category(11L)));

        var result = service.createRecurringTransaction(command(START_DATE, List.of(10L, 11L), 1L));

        var captor = ArgumentCaptor.forClass(RecurringTransactionCategory.class);
        verify(recurringTransactionCategoryRepo, times(2)).save(captor.capture());
        var links = captor.getAllValues();
        assertEquals(10L, links.get(0).getCategory().getId());
        assertEquals(11L, links.get(1).getCategory().getId());
        assertSame(result, links.get(0).getRecurringTransaction());
        assertSame(result, links.get(1).getRecurringTransaction());
    }

    @Test
    void testCreateRecurringTransactionWithForeignCategory() {
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.save(any(RecurringTransaction.class))).thenAnswer(i -> i.getArgument(0));
        // a 11-es kategória nem a useré, ezért nem jön vissza
        when(categoryRepo.findAllByIdsForUser(List.of(10L, 11L), 1L)).thenReturn(List.of(category(10L)));

        assertThrowsExactly(
                IllegalArgumentException.class,
                () -> service.createRecurringTransaction(command(START_DATE, List.of(10L, 11L), 1L)));
        verify(recurringTransactionCategoryRepo, never()).save(any());
    }

    @Test
    void testCreateRecurringTransactionNotExistingWallet() {
        when(walletLookupService.getWalletById(1L)).thenThrow(new EntityNotFoundException("Wallet not found"));

        assertThrowsExactly(
                EntityNotFoundException.class,
                () -> service.createRecurringTransaction(command(START_DATE, List.of(), 1L)));
        verify(recurringTransactionRepo, never()).save(any());
    }

    // UPDATE

    @Test
    void testUpdateRecurringTransaction() {
        var existing = existing();
        when(walletLookupService.getWalletById(2L)).thenReturn(otherWallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        var command = new RecurringTransactionSaveCommand(
                "Spotify",
                new BigDecimal("2000"),
                START_DATE,
                RecurrenceIntervalEnum.WEEKLY,
                TransactionTypeEnum.INCOME,
                List.of(),
                2L,
                false);
        service.updateRecurringTransaction(5L, command);

        verify(recurringTransactionRepo).save(existing);
        assertEquals("Spotify", existing.getName());
        assertEquals(new BigDecimal("2000"), existing.getPriceSum());
        assertEquals(RecurrenceIntervalEnum.WEEKLY, existing.getRecurrenceInterval());
        assertEquals(TransactionTypeEnum.INCOME, existing.getTransactionType());
        assertSame(otherWallet, existing.getWallet());
    }

    /**
     * Ha a küldött dátum megegyezik a következő esedékességgel, a kezdő dátum
     * marad (pl. a hónap végi levonások miatt kell az eredeti nap)
     */
    @Test
    void testUpdateRecurringTransactionKeepsStartDate() {
        var existing = existing();
        existing.setNextOccurrenceDate(START_DATE.plusMonths(1));
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        service.updateRecurringTransaction(5L, command(START_DATE.plusMonths(1), List.of(), 1L));

        assertEquals(START_DATE, existing.getStartDate());
        assertEquals(START_DATE.plusMonths(1), existing.getNextOccurrenceDate());
    }

    /**
     * Ha a következő előfordulás dátuma megváltozik, akkor új kezdő dátum lesz
     */
    @Test
    void testUpdateRecurringTransactionResetsStartDate() {
        var existing = existing();
        existing.setNextOccurrenceDate(START_DATE.plusMonths(1));
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        var newNextOccurrenceDate = START_DATE.plusDays(10);
        service.updateRecurringTransaction(5L, command(newNextOccurrenceDate, List.of(), 1L));

        assertEquals(newNextOccurrenceDate, existing.getStartDate());
        assertEquals(newNextOccurrenceDate, existing.getNextOccurrenceDate());
    }

    /**
     * A régi kategória kapcsolatokat törli és flush-ol, mielőtt az újakat
     * elmentené (különben a unique key-be ütközne)
     */
    @Test
    void testUpdateRecurringTransactionReplacesCategoryLinks() {
        var existing = existing();
        var oldLinks = List.of(new RecurringTransactionCategory(existing, category(10L)));
        existing.setCategoryLinks(oldLinks);
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));
        when(categoryRepo.findAllByIdsForUser(List.of(10L, 12L), 1L)).thenReturn(List.of(category(10L), category(12L)));

        service.updateRecurringTransaction(5L, command(START_DATE, List.of(10L, 12L), 1L));

        InOrder order = inOrder(recurringTransactionCategoryRepo);
        order.verify(recurringTransactionCategoryRepo).deleteAll(oldLinks);
        order.verify(recurringTransactionCategoryRepo).flush();
        order.verify(recurringTransactionCategoryRepo, times(2)).save(any(RecurringTransactionCategory.class));
    }

    @Test
    void testUpdateRecurringTransactionRestartsStopped() {
        var existing = existing();
        existing.setStatus(RecurringTransactionStatusEnum.STOPPED);
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        service.updateRecurringTransaction(5L, command(START_DATE, List.of(), 1L, true));

        assertEquals(RecurringTransactionStatusEnum.ACTIVE, existing.getStatus());
        verify(recurringTransactionRepo).save(existing);
    }

    /**
     * Csak megállított ismétlődő tranzakció indítható újra
     */
    @Test
    void testUpdateRecurringTransactionRestartActive() {
        var existing = existing();
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        assertThrowsExactly(
                IllegalArgumentException.class,
                () -> service.updateRecurringTransaction(5L, command(START_DATE, List.of(), 1L, true)));
        verify(recurringTransactionRepo, never()).save(any());
    }

    /**
     * Restart nélkül a megállított tranzakció szerkeszthető, és megállítva marad
     */
    @Test
    void testUpdateRecurringTransactionStoppedWithoutRestart() {
        var existing = existing();
        existing.setStatus(RecurringTransactionStatusEnum.STOPPED);
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        service.updateRecurringTransaction(5L, command(START_DATE, List.of(), 1L));

        assertEquals(RecurringTransactionStatusEnum.STOPPED, existing.getStatus());
        verify(recurringTransactionRepo).save(existing);
    }

    @Test
    void testUpdateRecurringTransactionNotExisting() {
        when(walletLookupService.getWalletById(1L)).thenReturn(wallet);
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.empty());

        assertThrowsExactly(
                EntityNotFoundException.class,
                () -> service.updateRecurringTransaction(5L, command(START_DATE, List.of(), 1L)));
        verify(recurringTransactionRepo, never()).save(any());
        verify(recurringTransactionCategoryRepo, never()).deleteAll(any());
    }

    @Test
    void testUpdateRecurringTransactionNotExistingWallet() {
        when(walletLookupService.getWalletById(1L)).thenThrow(new EntityNotFoundException("Wallet not found"));

        assertThrowsExactly(
                EntityNotFoundException.class,
                () -> service.updateRecurringTransaction(5L, command(START_DATE, List.of(), 1L)));
        verify(recurringTransactionRepo, never()).save(any());
    }

    @Test
    void testListRecurringTransactions() {
        var list = List.of(existing());
        when(recurringTransactionRepo.findAllForUser(1L)).thenReturn(list);

        assertSame(list, service.listRecurringTransactions());
    }

    @Test
    void testGetRecurringTransactionById() {
        var existing = existing();
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        assertSame(existing, service.getRecurringTransactionByIdForActualUser(5L));
    }

    @Test
    void testGetRecurringTransactionByIdNotExisting() {
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.empty());

        assertThrowsExactly(EntityNotFoundException.class, () -> service.getRecurringTransactionByIdForActualUser(5L));
    }

    @Test
    void testStopRecurringTransaction() {
        var existing = existing();
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        service.stopRecurringTransaction(5L);

        assertEquals(RecurringTransactionStatusEnum.STOPPED, existing.getStatus());
        verify(recurringTransactionRepo).save(existing);
    }

    @Test
    void testStopRecurringTransactionNotExisting() {
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.empty());

        assertThrowsExactly(EntityNotFoundException.class, () -> service.stopRecurringTransaction(5L));
        verify(recurringTransactionRepo, never()).save(any());
    }

    @Test
    void testDeleteRecurringTransaction() {
        var existing = existing();
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.of(existing));

        service.deleteRecurringTransaction(5L);

        verify(recurringTransactionRepo).delete(existing);
    }

    @Test
    void testDeleteRecurringTransactionNotExisting() {
        when(recurringTransactionRepo.findByIdForUser(5L, 1L)).thenReturn(Optional.empty());

        assertThrowsExactly(EntityNotFoundException.class, () -> service.deleteRecurringTransaction(5L));
        verify(recurringTransactionRepo, never()).delete(any());
    }

    @Test
    void testDeleteAllForWallet() {
        var recurringTransactions = List.of(existing(), existing());
        when(recurringTransactionRepo.findByWalletId(1L)).thenReturn(recurringTransactions);

        service.deleteAllForWallet(1L);

        verify(recurringTransactionRepo).deleteAll(recurringTransactions);
    }

    private RecurringTransactionSaveCommand command(LocalDate startDate, List<Long> categoryIds, Long walletId) {
        return command(startDate, categoryIds, walletId, false);
    }

    private RecurringTransactionSaveCommand command(
            LocalDate startDate, List<Long> categoryIds, Long walletId, boolean isRestartMode) {
        return new RecurringTransactionSaveCommand(
                "Netflix",
                new BigDecimal("-4500"),
                startDate,
                RecurrenceIntervalEnum.MONTHLY,
                TransactionTypeEnum.OUTCOME,
                categoryIds,
                walletId,
                isRestartMode);
    }

    @Test
    void testGenerateTransactionFromTemplateCreatesTransactionAndMovesNextOccurrence() {
        var recurringTransaction = existing();
        var command = mock(TransactionSaveCommand.class);
        when(recurringTransactionRepo.findDueRecurringTransactionByIdForUpdate(5L, START_DATE))
                .thenReturn(Optional.of(recurringTransaction));
        when(transactionFactory.createTransactionCommandFromRecurrentTransactionTemplate(
                        recurringTransaction, START_DATE))
                .thenReturn(command);

        service.generateTransactionFromTemplate(5L, START_DATE);

        // a frissen betöltött példányból generál, nem a scheduler által listázottból
        verify(transactionService).createTransactionFromRecurringTransaction(command, recurringTransaction);
        assertEquals(START_DATE.plusMonths(1), recurringTransaction.getNextOccurrenceDate());
        verify(recurringTransactionRepo).save(recurringTransaction);
    }

    /**
     * Lemaradt előfordulások: date-ig (azt is beleértve) mindegyik létrejön, a saját napjára
     */
    @Test
    void testGenerateTransactionFromTemplateCatchesUpAllMissedOccurrences() {
        var recurringTransaction = existing();
        LocalDate runDate = START_DATE.plusMonths(2);
        when(recurringTransactionRepo.findDueRecurringTransactionByIdForUpdate(5L, runDate))
                .thenReturn(Optional.of(recurringTransaction));
        when(transactionFactory.createTransactionCommandFromRecurrentTransactionTemplate(
                        eq(recurringTransaction), any(LocalDate.class)))
                .thenAnswer(invocation -> mock(TransactionSaveCommand.class));

        int created = service.generateTransactionFromTemplate(5L, runDate);

        assertEquals(3, created);
        InOrder inOrder = inOrder(transactionFactory);
        inOrder.verify(transactionFactory)
                .createTransactionCommandFromRecurrentTransactionTemplate(recurringTransaction, START_DATE);
        inOrder.verify(transactionFactory)
                .createTransactionCommandFromRecurrentTransactionTemplate(
                        recurringTransaction, START_DATE.plusMonths(1));
        inOrder.verify(transactionFactory)
                .createTransactionCommandFromRecurrentTransactionTemplate(
                        recurringTransaction, START_DATE.plusMonths(2));
        verify(transactionService, times(3)).createTransactionFromRecurringTransaction(any(), eq(recurringTransaction));
        assertEquals(START_DATE.plusMonths(3), recurringTransaction.getNextOccurrenceDate());
        // egyszer menti, a ciklus végén
        verify(recurringTransactionRepo, times(1)).save(recurringTransaction);
    }

    /**
     * Futásonként legfeljebb MAX_CATCH_UP_PER_RUN jön létre, a maradékot a következő futás folytatja
     */
    @Test
    void testGenerateTransactionFromTemplateStopsAtTheCatchUpLimit() {
        var recurringTransaction = existing();
        recurringTransaction.setRecurrenceInterval(RecurrenceIntervalEnum.WEEKLY);
        LocalDate runDate = START_DATE.plusWeeks(150);
        when(recurringTransactionRepo.findDueRecurringTransactionByIdForUpdate(5L, runDate))
                .thenReturn(Optional.of(recurringTransaction));
        when(transactionFactory.createTransactionCommandFromRecurrentTransactionTemplate(
                        eq(recurringTransaction), any(LocalDate.class)))
                .thenAnswer(invocation -> mock(TransactionSaveCommand.class));

        int created = service.generateTransactionFromTemplate(5L, runDate);

        assertEquals(RecurringTransactionService.MAX_CATCH_UP_PER_RUN, created);
        verify(transactionService, times(RecurringTransactionService.MAX_CATCH_UP_PER_RUN))
                .createTransactionFromRecurringTransaction(any(), eq(recurringTransaction));
        // a 101. előfordulásnál folytatja
        assertEquals(
                START_DATE.plusWeeks(RecurringTransactionService.MAX_CATCH_UP_PER_RUN),
                recurringTransaction.getNextOccurrenceDate());
    }

    /**
     * Mind vagy egyik sem: ha egy előfordulás hibát dob, a kivétel továbbmegy (a @Transactional
     * visszagörgeti a már létrehozottakat), és a sablon nem mentődik a továbbléptetett dátummal
     */
    @Test
    void testGenerateTransactionFromTemplatePropagatesFailureWithoutSaving() {
        var recurringTransaction = existing();
        LocalDate runDate = START_DATE.plusMonths(2);
        when(recurringTransactionRepo.findDueRecurringTransactionByIdForUpdate(5L, runDate))
                .thenReturn(Optional.of(recurringTransaction));
        when(transactionFactory.createTransactionCommandFromRecurrentTransactionTemplate(
                        eq(recurringTransaction), any(LocalDate.class)))
                .thenAnswer(invocation -> mock(TransactionSaveCommand.class));
        when(transactionService.createTransactionFromRecurringTransaction(any(), eq(recurringTransaction)))
                .thenReturn(null)
                .thenThrow(new IllegalArgumentException("broken"));

        assertThrowsExactly(IllegalArgumentException.class, () -> service.generateTransactionFromTemplate(5L, runDate));

        verify(transactionService, times(2)).createTransactionFromRecurringTransaction(any(), eq(recurringTransaction));
        verify(recurringTransactionRepo, never()).save(any());
    }

    @Test
    void testGenerateTransactionFromTemplateSkipsWhenNoLongerDue() {
        // a listázás óta leállították, törölték vagy már legenerálta egy másik futás
        when(recurringTransactionRepo.findDueRecurringTransactionByIdForUpdate(5L, START_DATE))
                .thenReturn(Optional.empty());

        service.generateTransactionFromTemplate(5L, START_DATE);

        verifyNoInteractions(transactionFactory, transactionService);
        verify(recurringTransactionRepo, never()).save(any());
    }

    private RecurringTransaction existing() {
        var recurringTransaction = new RecurringTransaction(
                "Netflix",
                new BigDecimal("-4500"),
                START_DATE,
                RecurrenceIntervalEnum.MONTHLY,
                TransactionTypeEnum.OUTCOME,
                wallet);
        recurringTransaction.setId(5L);
        recurringTransaction.setCategoryLinks(List.of());
        return recurringTransaction;
    }

    private Category category(Long id) {
        var category = new Category();
        category.setId(id);
        return category;
    }
}
