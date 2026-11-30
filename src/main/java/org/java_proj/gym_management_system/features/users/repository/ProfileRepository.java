package org.java_proj.gym_management_system.features.users.repository;

import org.java_proj.gym_management_system.features.profile.dto.request.ProfileProjection;
import org.java_proj.gym_management_system.model.Profile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProfileRepository extends JpaRepository<Profile, Long> {
    Optional<Profile> findByUser_Id(Long userId);

    @Query("SELECT p.user.id, p.name FROM Profile p WHERE p.user.id IN :userIds")
    List<Object[]> findNamesByUserIds(@Param("userIds") Collection<Long> userIds);

    @Query("SELECT p.name as name, p.phone as phone, p.nrc as nrc, p.dob as dob," +
            " p.profilePic as profilePic, p.address as address, p.gender as gender FROM Profile p WHERE p.user.id = :userId")
    Optional<ProfileProjection> findProfileSummaryByUserId(@Param("userId") Long userId);

}
