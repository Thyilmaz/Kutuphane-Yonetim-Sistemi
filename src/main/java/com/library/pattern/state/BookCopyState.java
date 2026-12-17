package com.library.pattern.state;

public interface BookCopyState {
    String getStatusName();
    void borrow(BookCopyContext copy);
    void returnCopy(BookCopyContext copy);
    void reserve(BookCopyContext copy);
}