package com.library.pattern.state;

public class BookCopyContext {
    private int copyId;
    private BookCopyState state;

    public BookCopyContext(int copyId, String initialStatus) {
        this.copyId = copyId;
        this.state = switch (initialStatus) {
            case "BORROWED" -> new BorrowedState();
            case "RESERVED" -> new ReservedState();
            default -> new AvailableState();
        };
    }

    public void setState(BookCopyState state) { this.state = state; }
    public BookCopyState getState() { return state; }
    public String getStatusName() { return state.getStatusName(); }
    public int getCopyId() { return copyId; }

    public void borrow() { state.borrow(this); }
    public void returnCopy() { state.returnCopy(this); }
    public void reserve() { state.reserve(this); }
}