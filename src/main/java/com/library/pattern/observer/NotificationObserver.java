package com.library.pattern.observer;

import com.library.model.BaseNotification;

public interface NotificationObserver {
    void update(BaseNotification notification);
}