package com.library.pattern.strategy;

public class StudentDiscountFineStrategy implements FineCalculationStrategy {
    @Override
    public double calculateFine(long overdueDays, double dailyRate) {
        return overdueDays > 0 ? overdueDays * dailyRate * 0.5 : 0.0;
    }
}