package com.moneytransfer.notification;

import com.moneytransfer.account.Customer;

public enum NotificationChannel {

    SMS {
        @Override
        String addressOf(Customer customer) {
            return customer.getPhone();
        }
    },
    EMAIL {
        @Override
        String addressOf(Customer customer) {
            return customer.getEmail();
        }
    };

    abstract String addressOf(Customer customer);
}
