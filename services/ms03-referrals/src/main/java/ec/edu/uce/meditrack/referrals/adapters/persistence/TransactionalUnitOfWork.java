package ec.edu.uce.meditrack.referrals.adapters.persistence;

import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs the work in one database transaction: the referral and its event are committed together, or
 * an exception rolls both back. The repositories join the transaction that is open.
 */
@Component
class TransactionalUnitOfWork implements UnitOfWork {

    private final TransactionTemplate transaction;

    TransactionalUnitOfWork(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public <T> T run(Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }
}
