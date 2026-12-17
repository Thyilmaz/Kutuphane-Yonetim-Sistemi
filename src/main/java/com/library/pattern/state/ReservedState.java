package com.library.pattern.state;

public class ReservedState implements BookCopyState {
    @Override
    public String getStatusName() { return "RESERVED"; }

    @Override
    public void borrow(BookCopyContext copy) {
        copy.setState(new BorrowedState());
    }

    @Override
    public void returnCopy(BookCopyContext copy) {
        copy.setState(new AvailableState());
    }

    @Override
    public void reserve(BookCopyContext copy) {
        throw new IllegalStateException("Bu kopya zaten rezerve edilmiş.");
    }
}