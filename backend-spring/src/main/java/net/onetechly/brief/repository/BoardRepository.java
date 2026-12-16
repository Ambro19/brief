package net.onetechly.brief.repository;

import net.onetechly.brief.entity.Board;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Data access for boards (3.0.0; owners 3.1.0). Every method is a derived query. */
public interface BoardRepository extends JpaRepository<Board, Integer> {

    /** The boards one member runs. Uses the index on owner_id (V9). */
    List<Board> findByOwnerId(Integer ownerId);

    /** How many boards one member runs: the limit on creating boards. */
    long countByOwnerId(Integer ownerId);
}
