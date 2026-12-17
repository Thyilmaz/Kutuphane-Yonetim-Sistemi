package com.library.pattern.strategy;

public class StandardFineStrategy implements FineCalculationStrategy {
    @Override
    public double calculateFine(long overdueDays, double dailyRate) {
        return overdueDays > 0 ? overdueDays * dailyRate : 0.0;
    }
}