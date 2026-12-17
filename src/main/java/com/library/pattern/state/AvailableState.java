package com.library.pattern.state;

public class AvailableState implements BookCopyState {
    @Override
    public String getStatusName() { return "AVAILABLE"; }

    @Override
    public void borrow(BookCopyContext copy) {
        copy.setState(new BorrowedState());
    }

    @Override
    public void returnCopy(BookCopyContext copy) {
        throw new IllegalStateException("Rafta olan bir kitap zaten iade edilmiştir.");
    }

    @Override
    public void reserve(BookCopyContext copy) {
        copy.setState(new ReservedState());
    }
}