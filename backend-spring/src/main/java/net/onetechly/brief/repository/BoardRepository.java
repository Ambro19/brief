package net.onetechly.brief.repository;

import net.onetechly.brief.entity.Board;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for boards (3.0.0). JpaRepository's own methods are all that is needed so far. */
public interface BoardRepository extends JpaRepository<Board, Integer> {
}
