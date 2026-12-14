package com.lumi.repository;

import com.lumi.domain.TeacherVerification;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the TeacherVerification entity.
 */
@Repository
public interface TeacherVerificationRepository
    extends JpaRepository<TeacherVerification, Long>, JpaSpecificationExecutor<TeacherVerification>
{
    @Query(
        "select teacherVerification from TeacherVerification teacherVerification where teacherVerification.user.login = ?#{authentication.name}"
    )
    List<TeacherVerification> findByUserIsCurrentUser();

    @Query(
        "select teacherVerification from TeacherVerification teacherVerification where teacherVerification.reviewedBy.login = ?#{authentication.name}"
    )
    List<TeacherVerification> findByReviewedByIsCurrentUser();

    default Optional<TeacherVerification> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<TeacherVerification> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<TeacherVerification> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select teacherVerification from TeacherVerification teacherVerification left join fetch teacherVerification.user left join fetch teacherVerification.reviewedBy",
        countQuery = "select count(teacherVerification) from TeacherVerification teacherVerification"
    )
    Page<TeacherVerification> findAllWithToOneRelationships(Pageable pageable);

    @Query(
        "select teacherVerification from TeacherVerification teacherVerification left join fetch teacherVerification.user left join fetch teacherVerification.reviewedBy"
    )
    List<TeacherVerification> findAllWithToOneRelationships();

    @Query(
        "select teacherVerification from TeacherVerification teacherVerification left join fetch teacherVerification.user left join fetch teacherVerification.reviewedBy where teacherVerification.id =:id"
    )
    Optional<TeacherVerification> findOneWithToOneRelationships(@Param("id") Long id);

    Optional<TeacherVerification> findOneByUserId(Long userId);

    Optional<TeacherVerification> findOneByUserLogin(String login);

    Optional<TeacherVerification> findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select tv from TeacherVerification tv join fetch tv.user where tv.id = :id and tv.nationalIdHash is not null")
    Optional<TeacherVerification> findTaxVerificationForUpdate(@Param("id") Long id);

    @Query(
        value = "select tv from TeacherVerification tv join fetch tv.user left join fetch tv.reviewedBy " +
            "where tv.nationalIdHash is not null and (:status is null or tv.verificationStatus = :status) " +
            "order by tv.submittedAt desc, tv.id desc",
        countQuery = "select count(tv) from TeacherVerification tv " +
            "where tv.nationalIdHash is not null and (:status is null or tv.verificationStatus = :status)"
    )
    Page<TeacherVerification> findTaxVerificationsByStatus(@Param("status") String status, Pageable pageable);

    boolean existsByNationalIdHashAndUserIdNot(String nationalIdHash, Long userId);
}
