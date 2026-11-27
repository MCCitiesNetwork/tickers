package com.minecraftcitiesnetwork.tickers.storage;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class JdbcUrlTest {

    @Test
    void aUrlWithNoOptionsGetsBothTimeouts() {
        Assertions.assertEquals("jdbc:mariadb://localhost:3306/tickers?connectTimeout=10000&socketTimeout=30000",
                MariaDatabase.jdbcUrl("mariadb://localhost:3306/tickers"));
    }

    @Test
    void timeoutsAreAddedAfterTheOperatorsOwnOptions() {
        Assertions.assertEquals("jdbc:mariadb://db:3306/tickers?useSsl=true&connectTimeout=10000&socketTimeout=30000",
                MariaDatabase.jdbcUrl("mariadb://db:3306/tickers?useSsl=true"));
    }

    @Test
    void aTimeoutTheOperatorSetIsLeftAlone() {
        Assertions.assertEquals("jdbc:mariadb://db:3306/tickers?socketTimeout=5000&connectTimeout=10000",
                MariaDatabase.jdbcUrl("mariadb://db:3306/tickers?socketTimeout=5000"));
        Assertions.assertEquals("jdbc:mariadb://db:3306/tickers?connectTimeout=1&socketTimeout=2",
                MariaDatabase.jdbcUrl("mariadb://db:3306/tickers?connectTimeout=1&socketTimeout=2"));
    }

    @Test
    void aMigrationHasNoLimitOnHowLongAnAnswerTakesNotEvenTheOperatorsOwn() {
        // Cut off part-way, a change to a big table would be half applied and run again at the next start.
        Assertions.assertEquals("jdbc:mariadb://localhost:3306/tickers?connectTimeout=10000",
                MariaDatabase.migrationUrl("mariadb://localhost:3306/tickers"));
        Assertions.assertEquals("jdbc:mariadb://db:3306/tickers?useSsl=true&connectTimeout=10000",
                MariaDatabase.migrationUrl("mariadb://db:3306/tickers?socketTimeout=5000&useSsl=true"));
        Assertions.assertEquals("jdbc:mariadb://db:3306/tickers?useSsl=true&connectTimeout=1",
                MariaDatabase.migrationUrl("mariadb://db:3306/tickers?useSsl=true&socketTimeout=5000&connectTimeout=1"));
        Assertions.assertEquals("jdbc:mariadb://db:3306/tickers?connectTimeout=10000",
                MariaDatabase.migrationUrl("mariadb://db:3306/tickers?socketTimeout=5000"));
    }
}
