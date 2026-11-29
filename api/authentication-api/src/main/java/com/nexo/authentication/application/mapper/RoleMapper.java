package com.nexo.authentication.application.mapper;

import com.nexo.authentication.domain.dto.response.RoleResponse;
import com.nexo.authentication.domain.entity.Role;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper
public interface RoleMapper {

    RoleResponse toResponse(Role role);

    List<RoleResponse> toResponseList(List<Role> roles);
}
