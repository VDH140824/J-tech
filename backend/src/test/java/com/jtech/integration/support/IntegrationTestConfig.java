package com.jtech.integration.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import javax.sql.DataSource;
import org.junit.jupiter.api.extension.*;

@TestConfiguration(proxyBeanMethods = false)
public class IntegrationTestConfig {
    public static class RequireTestDatabase implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            String url = System.getenv("JTECH_MYSQL_TEST_URL");
            return url == null || url.isBlank()
                ? ConditionEvaluationResult.disabled("Set JTECH_MYSQL_TEST_URL to run the MySQL integration suite")
                : ConditionEvaluationResult.enabled("Test database configured");
        }
    }

    // A dedicated datasource also prevents a local .env or Hikari override from selecting jtech.
    @Bean
    DataSource integrationDataSource() {
        String url = System.getenv("JTECH_MYSQL_TEST_URL");
        if (url == null || !url.matches("jdbc:mysql://[a-zA-Z0-9.-]+(:[0-9]+)?/jtech_test([?][^;#]*)?")) {
            throw new IllegalStateException("Use jdbc:mysql://localhost:3306/jtech_test with a test-only account");
        }
        return new DriverManagerDataSource(url, System.getenv("JTECH_MYSQL_TEST_USER"),
            System.getenv("JTECH_MYSQL_TEST_PASSWORD"));
    }
}
