package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.PlatformSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {
}

