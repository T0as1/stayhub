package stayhub.repository;

/** Operations common to every repository (Figure 10.9). */
public interface Repository<T> {
    /** Returns the entity or null when it does not exist. */
    T findById(long id);

    /** Inserts a new entity (id 0) or updates an existing one, and returns it with its id. */
    T save(T entity);
}
