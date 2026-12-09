package com.lottery.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.infrastructure.persistence.mapper.StockLedgerMapper;
import com.lottery.infrastructure.persistence.row.StockHoldRow;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;

class MyBatisStockLedgerTest {

    private static final long ACTIVITY = 5L;
    private static final TakeRef TAKE = new TakeRef("alice", 7);

    private final StockLedgerMapper mapper = mock(StockLedgerMapper.class);
    private final ShardTransactions transactions = mock(ShardTransactions.class);
    private final ParticipationRepository participations = mock(ParticipationRepository.class);
    private final MyBatisStockLedger ledger = new MyBatisStockLedger(mapper, transactions, participations);

    @BeforeEach
    void runTransactionsInline() {
        when(transactions.inMain(any())).thenAnswer(call -> ((TransactionCallback<?>) call.getArgument(0))
                .doInTransaction(mock(TransactionStatus.class)));
    }

    @Test
    void aClaimThatLostALockConflictIsTriedAgain() {
        when(mapper.insertClaim(ACTIVITY, "alice", 7))
                .thenThrow(new CannotAcquireLockException("Deadlock found when trying to get lock"))
                .thenReturn(1);
        when(mapper.countUnit(ACTIVITY)).thenReturn(1);

        assertThat(ledger.claim(ACTIVITY, TAKE)).isTrue();
        verify(mapper, times(2)).insertClaim(ACTIVITY, "alice", 7);
    }

    @Test
    void lockConflictsAreGivenUpAfterThreeAttempts() {
        when(mapper.deleteClaim(ACTIVITY, "alice", 7)).thenThrow(new CannotAcquireLockException("Deadlock"));

        assertThatThrownBy(() -> ledger.release(ACTIVITY, TAKE)).isInstanceOf(CannotAcquireLockException.class);
        verify(mapper, times(3)).deleteClaim(ACTIVITY, "alice", 7);
        verify(mapper, never()).uncountUnit(ACTIVITY);
    }

    /** Claim rows before the activity row, like every claim and release, so that they cannot deadlock. */
    @Test
    void startingALedgerSettlesItsClaimsBeforeLockingTheActivity() {
        when(mapper.insertClaim(ACTIVITY, "carol", 9)).thenReturn(1);
        when(mapper.countUnit(ACTIVITY)).thenReturn(0, 1);
        when(mapper.ledgerReady(ACTIVITY)).thenReturn(false);
        when(mapper.openClaims(ACTIVITY)).thenReturn(List.of(new StockHoldRow("alice", 7), new StockHoldRow("bob", 8)));
        when(participations.settleExpiredStock("alice", 7)).thenReturn(true);
        when(participations.settleExpiredStock("bob", 8)).thenReturn(false);
        when(participations.countTakes(ACTIVITY)).thenReturn(1L);
        when(mapper.startLedger(ACTIVITY, 1)).thenReturn(1);

        assertThat(ledger.claim(ACTIVITY, new TakeRef("carol", 9))).isTrue();
        InOrder order = inOrder(mapper);
        order.verify(mapper).confirmClaim(ACTIVITY, "alice", 7);
        order.verify(mapper).deleteClaim(ACTIVITY, "bob", 8);
        order.verify(mapper).startLedger(ACTIVITY, 1);
        verify(mapper, never()).uncountUnit(ACTIVITY);
    }
}
