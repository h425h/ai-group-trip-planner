package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.NotificationRepository;
import com.example.demo.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final TripMemberRepository tripMemberRepository;

    public List<Notification> getNotifications(Long userId) {
        List<Notification> notifications = notificationRepository.findByUserIdOrderByCreatedAtDesc(userId);
        for (Notification n : notifications) {
            if (n.getTrip() != null) {
                n.setNotifTripId(n.getTrip().getId());
                n.setNotifTripName(n.getTrip().getCity());
            }
        }
        return notifications;
    }

    public int getUnreadCount(Long userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public void markRead(Long notificationId, Long userId) {
        notificationRepository.findById(notificationId).ifPresent(n -> {
            if (n.getUser().getId().equals(userId)) {
                n.setRead(true);
                notificationRepository.save(n);
            }
        });
    }

    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.markAllRead(userId);
    }

    public void notifyUser(User user, Trip trip, String type, String message) {
        notificationRepository.save(Notification.builder()
                .user(user)
                .trip(trip)
                .type(type)
                .message(message)
                .build());
        trimNotifications(user.getId(), 10);
    }

    @Transactional
    public void trimNotifications(Long userId, int maxCount) {
        List<Notification> all = notificationRepository.findByUserIdOrderByCreatedAtDesc(userId);
        if (all.size() > maxCount) {
            List<Notification> toDelete = all.subList(maxCount, all.size());
            notificationRepository.deleteAll(toDelete);
        }
    }

    @Transactional
    public void clearAll(Long userId) {
        notificationRepository.deleteByUserId(userId);
    }

    public void notifyTripMembers(Trip trip, Long excludeUserId, String type, String message) {
        List<TripMember> members = tripMemberRepository.findByTripId(trip.getId());
        for (TripMember member : members) {
            if (!member.getUser().getId().equals(excludeUserId)) {
                notifyUser(member.getUser(), trip, type, message);
            }
        }
    }
}
