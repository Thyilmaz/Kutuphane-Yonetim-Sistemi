package com.library.pattern.observer;

import com.library.model.BaseNotification;
import java.util.ArrayList;
import java.util.List;

public class LibraryEventPublisher {
    private final List<NotificationObserver> observers = new ArrayList<>();

    public void addObserver(NotificationObserver observer) {
        observers.add(observer);
    }

    public void notifyAllObservers(BaseNotification notification) {
        for (NotificationObserver observer : observers) {
            observer.update(notification);
        }
    }
}