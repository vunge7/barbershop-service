package ao.barbershop.visits;

import java.time.YearMonth;

/** Publicado quando um atendimento é criado, alterado ou anulado: a receita do mês indicado mudou. */
public record VisitsChangedEvent(YearMonth period) {
}
