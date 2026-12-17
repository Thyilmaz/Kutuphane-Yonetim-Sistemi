package com.library.pattern.state;

public class BorrowedState implements BookCopyState {
    @Override
    public String getStatusName() {
        return "BORROWED";
    }

    @Override
    public void borrow(BookCopyContext copy) {
        throw new IllegalStateException("Bu kopya şu an ödünçte, başkasına verilemez!");
    }

    @Override
    public void returnCopy(BookCopyContext copy) {
        copy.setState(new AvailableState());
    }

    @Override
    public void reserve(BookCopyContext copy) {
        throw new IllegalStateException("Ödünçteki kopya doğrudan rezerve edilemez.");
    }
}