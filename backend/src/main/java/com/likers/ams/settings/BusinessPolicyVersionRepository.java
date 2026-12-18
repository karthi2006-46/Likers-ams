package com.likers.ams.settings;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BusinessPolicyVersionRepository extends JpaRepository<BusinessPolicyVersion, Long> {
    long countByPolicyName(String policyName);

    List<BusinessPolicyVersion> findByPolicyNameOrderByCreatedAtUtcDesc(String policyName);
}
