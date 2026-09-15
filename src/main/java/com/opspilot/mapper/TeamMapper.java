package com.opspilot.mapper;

import com.opspilot.dto.response.TeamResponse;
import com.opspilot.model.Team;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TeamMapper {

    TeamResponse toResponse(Team team);

    List<TeamResponse> toResponseList(List<Team> teams);
}
