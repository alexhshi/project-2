/**
 * User persistence uses Spring Data JPA through UserRepository and JpaUserDao.
 * UserDao preserves the account service contract during migration. The inherited
 * JDBC implementations remain for historical scripts and the pending account migration.
 */
package org.example.repository;
