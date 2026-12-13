package io.github.danielreker.smartquizzes.mappers;

import io.github.danielreker.smartquizzes.dao.entities.auth.FullName;
import io.github.danielreker.smartquizzes.dao.entities.auth.UserEntity;
import io.github.danielreker.smartquizzes.web.dtos.auth.FullNameDto;
import io.github.danielreker.smartquizzes.web.dtos.auth.UserResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface UserMapper {

    @Mapping(target = "isRegistered", ignore = true)
    UserResponse toResponse(UserEntity entity);

    FullNameDto toDto(FullName entity);

    FullName toEntity(FullNameDto dto);

}
