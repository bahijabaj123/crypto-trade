package com.cryptotrade.backend.repository;

import com.cryptotrade.backend.model.JournalAudit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface JournalAuditRepository extends JpaRepository<JournalAudit, Long> {

  /** Les plus recentes d'abord ; la taille est donnee par le Pageable. */
  List<JournalAudit> findAllByOrderByDateDescIdDesc(Pageable page);

  // ---- chaine de hachage ----

  JournalAudit findTopBySeqIsNotNullOrderBySeqDesc();

  List<JournalAudit> findBySeqGreaterThanOrderBySeqAsc(Long seq, Pageable page);

  List<JournalAudit> findBySeqIsNotNullOrderBySeqDesc(Pageable page);

  /** Reserve a la demonstration : modifie une ligne SANS recalculer l'empreinte (comme le ferait un pirate). */
  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("update JournalAudit j set j.details = :details where j.seq = :seq")
  int alterer(@Param("seq") Long seq, @Param("details") String details);

  /** Reserve a la demonstration : vide la chaine (les anciennes lignes sans seq restent). */
  @Modifying(clearAutomatically = true)
  @Transactional
  @Query("delete from JournalAudit j where j.seq is not null")
  int supprimerChaine();
}
