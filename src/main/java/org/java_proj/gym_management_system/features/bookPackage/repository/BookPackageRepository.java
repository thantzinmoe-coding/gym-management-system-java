package org.java_proj.gym_management_system.features.bookPackage.repository;

import jakarta.validation.constraints.NotNull;
import org.java_proj.gym_management_system.common.constant.MemberStatus;
import org.java_proj.gym_management_system.features.superAdmin.dto.response.BookingDetailResponse;
import org.java_proj.gym_management_system.model.Booking;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface BookPackageRepository extends JpaRepository<Booking, Long> {

    // Existing methods
    @Query("SELECT COUNT(b) > 0 FROM Booking b WHERE b.user.id = :memberId AND b.memberStatus IN :activeStatuses")
    boolean hasActiveBooking(@Param("memberId") Long memberId, @Param("activeStatuses") List<MemberStatus> activeStatuses);

    @Query("SELECT b FROM Booking b WHERE b.user.id = :memberId AND b.memberStatus IN :activeStatuses")
    Optional<Booking> findActiveBookingByMemberId(@Param("memberId") Long memberId, @Param("activeStatuses") List<MemberStatus> activeStatuses);

    @Query("SELECT b FROM Booking b WHERE b.user.id = :memberId ORDER BY b.createdAt DESC")
    List<Booking> findBookingHistoryByMemberId(@Param("memberId") Long memberId);

    // New methods for the additional endpoints
    Page<Booking> findByMemberStatus(MemberStatus memberStatus, Pageable pageable);

    long countByMemberStatus(MemberStatus memberStatus);

    long countByMemberStatusIn(List<MemberStatus> memberStatuses);

    @Query("SELECT COUNT(b) FROM Booking b WHERE b.createdAt BETWEEN :startDate AND :endDate")
    long countBookingsByDateRange(@Param("startDate") LocalDateTime startDate, @Param("endDate") LocalDateTime endDate);

    @Query("SELECT gp.id, gp.name, COUNT(b) FROM Booking b " +
            "JOIN b.gymPackage gp " +
            "GROUP BY gp.id, gp.name " +
            "ORDER BY COUNT(b) DESC")
    List<Object[]> findTopBookedGymPackages(@Param("limit") int limit);

    /** Nightly lifecycle: bookings whose package has ended move from one status to another. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE Booking b SET b.memberStatus = :to, b.updatedAt = :now " +
            "WHERE b.memberStatus = :from AND b.gymPackage.id IN " +
            "(SELECT p.id FROM GymPackage p WHERE p.endDate < :today)")
    int moveEndedBookings(@Param("from") MemberStatus from, @Param("to") MemberStatus to,
                          @Param("today") java.time.LocalDate today, @Param("now") java.time.LocalDateTime now);

    boolean existsByUserIdAndMemberStatus(@NotNull(message = "Entity ID is required") Long entityId, MemberStatus status);

    /**
     * True when the member has a booking in this status whose package has not ended yet.
     * A booking is never closed automatically, so without the end-date check a member
     * whose package finished would stay blocked from booking again.
     */
    boolean existsByUserIdAndMemberStatusAndGymPackage_EndDateGreaterThanEqual(
            Long userId, MemberStatus status, java.time.LocalDate today);

    Page<Booking> findByUserId(Long memberId, Pageable pageable);

    Page<Booking> findByGymPackageId(Long packageId, Pageable pageable);

    Optional<Object> findByIdAndMemberStatus(Long bookingId, MemberStatus memberStatus);

    @Query("""
    SELECT new org.java_proj.gym_management_system.features.superAdmin.dto.response.BookingDetailResponse(
        b.id,
        m.id,
        m.profile.name,
        m.email,
        m.profile.phone,
        m.profile.nrc,
        m.profile.dob,
        m.profile.gender,
        m.userDetailInfo.weight,
        m.userDetailInfo.height,
        m.profile.address,
        m.userDetailInfo.goal,
        gp.id,
        gp.name,
        b.memberStatus
    )
    FROM Booking b
    JOIN b.user m
    JOIN b.gymPackage gp
    WHERE (:status IS NULL OR b.memberStatus = :status)
      AND (:keyword IS NULL OR :keyword = '' OR LOWER(m.profile.name) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')))
      AND (:memberId IS NULL OR m.id = :memberId)
      AND (:packageId IS NULL OR gp.id = :packageId)
    ORDER BY b.id DESC
""")
    Page<BookingDetailResponse> findPendingBookingsWithDetails(
            @Param("status") MemberStatus status,
            @Param("keyword") String keyword,
            @Param("memberId") Long memberId,
            @Param("packageId") Long packageId,
            Pageable pageable
    );

    @Query("SELECT COUNT(DISTINCT b.user.id) " +
            "FROM Booking b " +
            "JOIN AssignedGymPackage agp ON agp.gymPackage.id = b.gymPackage.id " +
            "WHERE agp.trainer.id = :trainerId")
    Long countDistinctUsersByTrainer(@Param("trainerId") Long trainerId);

    @Query("SELECT DISTINCT b.user.id " +
            "FROM Booking b " +
            "JOIN AssignedGymPackage agp ON agp.gymPackage.id = b.gymPackage.id " +
            "WHERE agp.trainer.id = :trainerId")
    List<Long> findDistinctMemberIdsByTrainer(@Param("trainerId") Long trainerId);

    @Query("SELECT DISTINCT agp.trainer.id " +
            "FROM Booking b " +
            "JOIN AssignedGymPackage agp ON agp.gymPackage.id = b.gymPackage.id " +
            "WHERE b.user.id = :memberId")
    List<Long> findDistinctTrainerIdsByMember(@Param("memberId") Long memberId);


    @Query("""
        SELECT b 
        FROM Booking b
        JOIN AssignedGymPackage agp ON agp.gymPackage = b.gymPackage
        WHERE agp.trainer.id = :trainerId
          AND b.memberStatus = org.java_proj.gym_management_system.common.constant.MemberStatus.ACTIVE
    """)
    Page<Booking> findActiveBookingsByTrainer(@Param("trainerId") Long trainerId, Pageable pageable);

    @Query("SELECT COUNT(DISTINCT b.user.id) FROM Booking b WHERE b.gymPackage.id = :gymPackageId AND b.memberStatus = :memberStatus")
    Long countDistinctUsersByGymPackageAndMemberStatus(Long gymPackageId, MemberStatus memberStatus);

    @Query("""
    SELECT DISTINCT b.user, b.memberStatus, b.gymPackage.name
    FROM Booking b
""")
    Page<Object[]> findBookedUsersWithStatus(Pageable pageable);

}
