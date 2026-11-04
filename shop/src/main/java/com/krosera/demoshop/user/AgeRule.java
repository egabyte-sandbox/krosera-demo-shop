package com.krosera.demoshop.user;

import java.time.LocalDate;
import java.time.Period;

/** Registration age policy. */
final class AgeRule {

    static final int MINIMUM = 18;
    static final int MAXIMUM = 100;

    private AgeRule() {
    }

    static void check(LocalDate birthDate, LocalDate today) {
        int age = Period.between(birthDate, today).getYears();
        if (age < MINIMUM) {
            throw new BusinessRuleViolationException("Registration requires age " + MINIMUM + " or older");
        }
        if (age > MAXIMUM) {
            throw new BusinessRuleViolationException(
                    "Birth date " + birthDate + " implies age " + age + ", above the supported maximum of " + MAXIMUM);
        }
    }
}
