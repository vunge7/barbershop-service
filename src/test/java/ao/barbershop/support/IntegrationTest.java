package ao.barbershop.support;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base dos testes de integração: um único PostgreSQL (Testcontainers) e um único contexto Spring
 * partilhados por todos os testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTest.TestBeans.class)
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @TestConfiguration
    static class TestBeans {

        @Bean
        TestPeriodLock testPeriodLock() {
            return new TestPeriodLock();
        }

        @Bean
        @Primary
        InMemoryReceiptStorage inMemoryReceiptStorage() {
            return new InMemoryReceiptStorage();
        }

        @Bean
        @Primary
        InMemoryIdentityAdmin inMemoryIdentityAdmin() {
            return new InMemoryIdentityAdmin();
        }
    }
}
