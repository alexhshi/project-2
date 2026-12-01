/**
 * Service layer: enforces authentication, validation, permissions, and banking rules.
 * AuthService handles registration and login; UserService returns flat personal
 * information DTOs and enforces staff access. BankingService preserves inherited
 * account rules with JPA persistence; account HTTP endpoints remain to be added.
 */
package org.example.service;
