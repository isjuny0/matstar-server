package com.matstar.friend.api.dto;

public record InviteProfileResponse(FriendResponse profile, boolean alreadyConnected) {
}
