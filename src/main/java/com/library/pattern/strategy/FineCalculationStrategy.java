package com.library.pattern.strategy;

public interface FineCalculationStrategy {
    double calculateFine(long overdueDays, double dailyRate);
}