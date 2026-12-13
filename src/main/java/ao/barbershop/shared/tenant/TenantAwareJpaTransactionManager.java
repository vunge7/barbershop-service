package ao.barbershop.shared.tenant;

import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Activa o filtro "tenantFilter" na sessão Hibernate de cada transacção nova, quando há tenant no contexto.
 * Como os repositórios Spring Data são transaccionais, todas as consultas passam por aqui.
 */
public class TenantAwareJpaTransactionManager extends JpaTransactionManager {

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        TenantContext.current().ifPresent(tenantId -> {
            EntityManagerHolder holder =
                    (EntityManagerHolder) TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
            if (holder != null) {
                holder.getEntityManager().unwrap(Session.class)
                        .enableFilter(TenantEntity.FILTER)
                        .setParameter(TenantEntity.PARAM, tenantId);
            }
        });
    }
}
