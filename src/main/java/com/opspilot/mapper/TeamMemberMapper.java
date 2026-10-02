package com.opspilot.mapper;

import com.opspilot.dto.response.TeamMemberResponse;
import com.opspilot.model.TeamMember;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TeamMemberMapper {

    @Mapping(target = "userId", source = "user.id")
    @Mapping(target = "userName", source = "user.name")
    @Mapping(target = "userEmail", source = "user.email")
    TeamMemberResponse toResponse(TeamMember teamMember);

    List<TeamMemberResponse> toResponseList(
            List<TeamMember> teamMembers
    );
}
