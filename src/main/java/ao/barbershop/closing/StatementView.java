package ao.barbershop.closing;

import ao.barbershop.closing.domain.ClosingStatus;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Extracto do mês por pessoa: o que cada sócio e profissional recebe (um sócio-profissional tem 2 linhas). */
public record StatementView(YearMonth period, ClosingStatus status, boolean provisional, List<Person> people) {

    public record Person(String name, List<ClosingView.LineView> lines, BigDecimal gross, BigDecimal advances,
                         BigDecimal net) {
    }
}
