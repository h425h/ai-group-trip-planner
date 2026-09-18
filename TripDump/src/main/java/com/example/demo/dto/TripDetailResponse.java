package com.example.demo.dto;

import com.example.demo.model.*;
import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class TripDetailResponse {
    private Trip trip;
    private long inspirationCount;
    private long usedInspirationCount;
    private int memberCount;
    private List<MemberInfo> members;
    private List<Inspiration> inspirations;
    private List<ItineraryStop> itinerary;
    private List<BudgetItem> budgetItems;
    private List<Invitation> invitations;
    private List<com.example.demo.model.TripLeg> legs;

    @Data
    @Builder
    public static class MemberInfo {
        private Long userId;
        private String name;
        private String role;
    }
}
