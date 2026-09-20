package com.example.demo.service;

import com.example.demo.model.Friendship;
import com.example.demo.model.User;
import com.example.demo.repository.FriendshipRepository;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FriendshipService {

    private final FriendshipRepository friendshipRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    private void populate(Friendship f) {
        User s = f.getSender();
        f.setSenderId(s.getId());
        f.setSenderName(s.getName());
        f.setSenderEmail(s.getEmail());
        f.setSenderAvatarColor(s.getAvatarColor());
        f.setSenderProfilePicture(s.getProfilePicture());
        User r = f.getReceiver();
        f.setReceiverId(r.getId());
        f.setReceiverName(r.getName());
        f.setReceiverEmail(r.getEmail());
        f.setReceiverAvatarColor(r.getAvatarColor());
        f.setReceiverProfilePicture(r.getProfilePicture());
    }

    public List<Map<String, Object>> getFriends(Long userId) {
        return friendshipRepository.findAcceptedFriendships(userId).stream().map(f -> {
            populate(f);
            boolean iAmSender = f.getSenderId().equals(userId);
            return Map.<String, Object>of(
                "friendshipId", f.getId(),
                "friendId", iAmSender ? f.getReceiverId() : f.getSenderId(),
                "name", iAmSender ? f.getReceiverName() : f.getSenderName(),
                "email", iAmSender ? f.getReceiverEmail() : f.getSenderEmail(),
                "avatarColor", String.valueOf(iAmSender ? f.getReceiverAvatarColor() : f.getSenderAvatarColor()),
                "profilePicture", String.valueOf(iAmSender ? f.getReceiverProfilePicture() : f.getSenderProfilePicture()),
                "since", f.getCreatedAt().toString()
            );
        }).collect(Collectors.toList());
    }

    public List<Friendship> getPendingReceived(Long userId) {
        List<Friendship> list = friendshipRepository.findPendingReceived(userId);
        list.forEach(this::populate);
        return list;
    }

    public List<Friendship> getPendingSent(Long userId) {
        List<Friendship> list = friendshipRepository.findPendingSent(userId);
        list.forEach(this::populate);
        return list;
    }

    public Friendship sendRequest(Long senderId, String receiverEmail) {
        User sender = userRepository.findById(senderId)
                .orElseThrow(() -> new IllegalStateException("User not found"));
        if (sender.getEmail().equalsIgnoreCase(receiverEmail)) {
            throw new IllegalArgumentException("You can't add yourself as a friend");
        }
        User receiver = userRepository.findByEmail(receiverEmail)
                .orElseThrow(() -> new IllegalArgumentException("No user found with that email"));

        var existing = friendshipRepository.findBetween(senderId, receiver.getId());
        if (existing.isPresent()) {
            Friendship f = existing.get();
            if ("ACCEPTED".equals(f.getStatus())) {
                throw new IllegalArgumentException("You're already friends");
            }
            if ("PENDING".equals(f.getStatus())) {
                if (f.getSender().getId().equals(senderId)) {
                    throw new IllegalArgumentException("Friend request already sent");
                }
                f.setStatus("ACCEPTED");
                friendshipRepository.save(f);
                populate(f);
                return f;
            }
            if ("DECLINED".equals(f.getStatus())) {
                f.setSender(sender);
                f.setReceiver(receiver);
                f.setStatus("PENDING");
                f.setCreatedAt(java.time.LocalDateTime.now());
                friendshipRepository.save(f);
                populate(f);
                return f;
            }
        }

        Friendship f = Friendship.builder().sender(sender).receiver(receiver).build();
        friendshipRepository.save(f);
        notificationService.notifyUser(receiver, null, "FRIEND_REQUEST", sender.getName() + " sent you a friend request");
        populate(f);
        return f;
    }

    public Friendship acceptRequest(Long friendshipId, Long userId) {
        Friendship f = friendshipRepository.findById(friendshipId)
                .orElseThrow(() -> new IllegalArgumentException("Request not found"));
        if (!f.getReceiver().getId().equals(userId)) {
            throw new IllegalArgumentException("Not your request to accept");
        }
        if (!"PENDING".equals(f.getStatus())) {
            throw new IllegalArgumentException("Request is no longer pending");
        }
        f.setStatus("ACCEPTED");
        friendshipRepository.save(f);
        populate(f);
        return f;
    }

    public Friendship declineRequest(Long friendshipId, Long userId) {
        Friendship f = friendshipRepository.findById(friendshipId)
                .orElseThrow(() -> new IllegalArgumentException("Request not found"));
        if (!f.getReceiver().getId().equals(userId)) {
            throw new IllegalArgumentException("Not your request to decline");
        }
        if (!"PENDING".equals(f.getStatus())) {
            throw new IllegalArgumentException("Request is no longer pending");
        }
        f.setStatus("DECLINED");
        friendshipRepository.save(f);
        populate(f);
        return f;
    }

    public void removeFriend(Long friendshipId, Long userId) {
        Friendship f = friendshipRepository.findById(friendshipId)
                .orElseThrow(() -> new IllegalArgumentException("Friendship not found"));
        if (!f.getSender().getId().equals(userId) && !f.getReceiver().getId().equals(userId)) {
            throw new IllegalArgumentException("Not your friendship");
        }
        friendshipRepository.delete(f);
    }

    public void cancelRequest(Long friendshipId, Long userId) {
        Friendship f = friendshipRepository.findById(friendshipId)
                .orElseThrow(() -> new IllegalArgumentException("Request not found"));
        if (!f.getSender().getId().equals(userId)) {
            throw new IllegalArgumentException("Not your request to cancel");
        }
        if (!"PENDING".equals(f.getStatus())) {
            throw new IllegalArgumentException("Request is no longer pending");
        }
        friendshipRepository.delete(f);
    }

    public List<Map<String, Object>> searchUsers(String query, Long currentUserId) {
        if (query == null || query.trim().length() < 2) return List.of();
        return userRepository.searchByNameOrEmail(query.trim()).stream()
                .filter(u -> !u.getId().equals(currentUserId))
                .limit(10)
                .map(u -> {
                    var friendship = friendshipRepository.findBetween(currentUserId, u.getId());
                    String friendStatus = friendship.map(Friendship::getStatus).orElse(null);
                    Long friendshipId = friendship.map(Friendship::getId).orElse(null);
                    Boolean iAmSender = friendship.map(f -> f.getSender().getId().equals(currentUserId)).orElse(null);
                    return Map.<String, Object>of(
                        "id", u.getId(),
                        "name", u.getName(),
                        "email", u.getEmail(),
                        "avatarColor", String.valueOf(u.getAvatarColor()),
                        "profilePicture", String.valueOf(u.getProfilePicture()),
                        "friendStatus", String.valueOf(friendStatus),
                        "friendshipId", String.valueOf(friendshipId),
                        "iAmSender", String.valueOf(iAmSender)
                    );
                })
                .collect(Collectors.toList());
    }
}
