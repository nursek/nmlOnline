package com.mg.nmlonline.domain.service;

import com.mg.nmlonline.domain.model.player.Player;
import com.mg.nmlonline.domain.model.board.Board;
import com.mg.nmlonline.domain.model.user.User;
import com.mg.nmlonline.infrastructure.repository.ResourceRepository;
import com.mg.nmlonline.infrastructure.repository.BoardAdminRepository;
import com.mg.nmlonline.infrastructure.repository.UserRepository;
import com.mg.nmlonline.infrastructure.repository.VehicleRepository;
import com.mg.nmlonline.mapper.BoardMapper;
import com.mg.nmlonline.mapper.PlayerMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AdminService — gestion du compte User (création/maj/suppression)")
class AdminServiceTest {

    private static final Long BOARD_ID = 1L;

    @Mock
    PlayerImportService playerImportService;
    @Mock
    PlayerService playerService;
    @Mock
    BoardService boardService;
    @Mock
    BoardAdminRepository boardAdminRepository;
    @Mock
    UserService userService;
    @Mock
    UserRepository userRepository;
    @Mock
    ResourceRepository resourceRepository;
    @Mock
    VehicleRepository vehicleRepository;
    @Mock
    EntityManager entityManager;
    @Mock
    PlayerMapper playerMapper;
    @Mock
    BoardMapper boardMapper;
    @Mock
    AdminAuditService adminAuditService;

    @InjectMocks
    AdminService adminService;

    private static final String JSON = "{\"name\":\"lurio\",\"money\":0}";
    private static final String PLAYER_NAME = "lurio";
    private static final String PASSWORD = "s3cr3t";

    private Player newPlayer() {
        return new Player(PLAYER_NAME);
    }

    private Board preparationBoard() {
        Board board = new Board();
        board.setId(BOARD_ID);
        board.setCurrentTurn(0);
        return board;
    }

    @Test
    @DisplayName("password fourni + user inexistant → crée un nouveau User (role USER), encode, save et lie")
    void shouldCreateNewUserWhenImportingWithPassword() throws Exception {
        PlayerImportService.PlayerDTO dto = new PlayerImportService.PlayerDTO();
        dto.name = PLAYER_NAME;
        Player player = newPlayer();
        Player persisted = newPlayer();
        persisted.setId(42L);

        when(playerImportService.parse(JSON)).thenReturn(dto);
        when(playerImportService.importPlayer(dto, BOARD_ID)).thenReturn(player);
        when(playerService.findByName(BOARD_ID, PLAYER_NAME)).thenReturn(null);
        when(playerService.save(any(Player.class))).thenReturn(persisted);
        when(boardService.getBoardByIdForUpdate(BOARD_ID)).thenReturn(Optional.of(preparationBoard()));
        when(userRepository.findByUsername(PLAYER_NAME)).thenReturn(null);
        when(userService.encodePassword(PASSWORD)).thenReturn("hashed:" + PASSWORD);
        User savedUser = new User();
        savedUser.setId(7L);
        when(userRepository.save(any(User.class))).thenReturn(savedUser);

        Player result = adminService.importPlayer(JSON, PASSWORD, BOARD_ID);

        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User created = captor.getValue();
        assertEquals(PLAYER_NAME, created.getUsername());
        assertEquals("USER", created.getRole());
        assertEquals("hashed:" + PASSWORD, created.getPassword());
        assertEquals(7L, result.getUserId());
        verify(userService).encodePassword(PASSWORD);
    }

    @Test
    @DisplayName("user existant → mot de passe inchangé, compte simplement lié")
    void shouldReuseExistingUserWithoutChangingPassword() throws Exception {
        PlayerImportService.PlayerDTO dto = new PlayerImportService.PlayerDTO();
        dto.name = PLAYER_NAME;
        Player persisted = newPlayer();
        persisted.setId(42L);

        User existing = new User();
        existing.setId(7L);
        existing.setUsername(PLAYER_NAME);
        existing.setRole("USER");
        existing.setPassword("old-hash");

        when(playerImportService.parse(JSON)).thenReturn(dto);
        when(playerImportService.importPlayer(dto, BOARD_ID)).thenReturn(newPlayer());
        when(playerService.findByName(BOARD_ID, PLAYER_NAME)).thenReturn(null);
        when(playerService.save(any(Player.class))).thenReturn(persisted);
        when(boardService.getBoardByIdForUpdate(BOARD_ID)).thenReturn(Optional.of(preparationBoard()));
        when(userRepository.findByUsername(PLAYER_NAME)).thenReturn(existing);

        Player result = adminService.importPlayer(JSON, PASSWORD, BOARD_ID);

        assertEquals("old-hash", existing.getPassword());
        assertEquals(7L, result.getUserId());
        verify(userRepository, never()).save(any(User.class));
        verify(userService, never()).encodePassword(any());
    }

    @Test
    @DisplayName("user ADMIN existant → import refusé sans toucher au mot de passe")
    void shouldRefuseImportOnPlatformAdminAccount() throws Exception {
        PlayerImportService.PlayerDTO dto = new PlayerImportService.PlayerDTO();
        dto.name = PLAYER_NAME;
        Player persisted = newPlayer();
        persisted.setId(42L);

        User admin = new User();
        admin.setId(1L);
        admin.setUsername(PLAYER_NAME);
        admin.setRole("ADMIN");
        admin.setPassword("admin-hash");

        when(playerImportService.parse(JSON)).thenReturn(dto);
        when(playerImportService.importPlayer(dto, BOARD_ID)).thenReturn(newPlayer());
        when(playerService.findByName(BOARD_ID, PLAYER_NAME)).thenReturn(null);
        when(playerService.save(any(Player.class))).thenReturn(persisted);
        when(boardService.getBoardByIdForUpdate(BOARD_ID)).thenReturn(Optional.of(preparationBoard()));
        when(userRepository.findByUsername(PLAYER_NAME)).thenReturn(admin);

        assertThrows(SecurityException.class,
                () -> adminService.importPlayer(JSON, PASSWORD, BOARD_ID));

        assertEquals("admin-hash", admin.getPassword());
        assertNull(persisted.getUserId());
        verify(userRepository, never()).save(any(User.class));
        verify(userService, never()).encodePassword(any());
    }

    @Test
    @DisplayName("password fourni sur une partie démarrée → refus avant toute écriture")
    void refusesPasswordImportAfterStart() throws Exception {
        Board started = new Board();
        started.setId(BOARD_ID);
        started.setCurrentTurn(1);
        when(boardService.getBoardByIdForUpdate(BOARD_ID)).thenReturn(Optional.of(started));

        assertThrows(IllegalStateException.class,
                () -> adminService.importPlayer(JSON, PASSWORD, BOARD_ID));

        verifyNoInteractions(playerImportService);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("pseudo du bootstrap réservé → création de compte refusée")
    void refusesReservedAdminUsername() throws Exception {
        PlayerImportService.PlayerDTO dto = new PlayerImportService.PlayerDTO();
        dto.name = "admin";
        Player persisted = new Player("admin");
        persisted.setId(42L);
        when(playerImportService.parse("{\"name\":\"admin\"}")).thenReturn(dto);
        when(playerImportService.importPlayer(dto, BOARD_ID)).thenReturn(new Player("admin"));
        when(playerService.findByName(BOARD_ID, "admin")).thenReturn(null);
        when(playerService.save(any(Player.class))).thenReturn(persisted);
        when(boardService.getBoardByIdForUpdate(BOARD_ID)).thenReturn(Optional.of(preparationBoard()));
        when(userService.isReservedUsername("admin")).thenReturn(true);

        assertThrows(SecurityException.class,
                () -> adminService.importPlayer("{\"name\":\"admin\"}", PASSWORD, BOARD_ID));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("password blank → aucun compte User créé ni mis à jour")
    void shouldNotTouchUsersWhenPasswordBlank() throws Exception {
        PlayerImportService.PlayerDTO dto = new PlayerImportService.PlayerDTO();
        dto.name = PLAYER_NAME;
        Player persisted = newPlayer();
        persisted.setId(42L);

        when(playerImportService.parse(JSON)).thenReturn(dto);
        when(playerImportService.importPlayer(dto, BOARD_ID)).thenReturn(newPlayer());
        when(playerService.findByName(BOARD_ID, PLAYER_NAME)).thenReturn(null);
        when(playerService.save(any(Player.class))).thenReturn(persisted);

        Player result = adminService.importPlayer(JSON, "   ", BOARD_ID);

        assertNull(result.getUserId(), "Aucun userId ne doit être posé sans mot de passe");
        verify(userRepository, never()).findByUsername(any());
        verify(userRepository, never()).save(any(User.class));
        verify(userService, never()).encodePassword(any());
    }
    @Test
    @DisplayName("Un joueur non parsable est refusé avant toute écriture")
    void rejectsUnparsablePlayer() throws java.io.IOException {
        PlayerImportService.PlayerDTO dto = new PlayerImportService.PlayerDTO();
        when(playerImportService.parse("{}")).thenReturn(dto);
        when(playerImportService.importPlayer(dto, BOARD_ID)).thenReturn(null);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> adminService.importPlayer("{}", null, BOARD_ID));

        assertTrue(error.getMessage().contains("JSON"));
        verify(playerService, never()).save(any(Player.class));
    }
    @Test
    @DisplayName("deletePlayer ne touche jamais le compte global : il peut jouer dans une autre partie")
    void playerDeletionKeepsGlobalAccount() {
        Long playerId = 42L;
        Player player = newPlayer();
        player.setId(playerId);
        player.setUserId(9L);

        when(playerService.findById(playerId)).thenReturn(java.util.Optional.of(player));
        when(playerService.delete(playerId)).thenReturn(true);

        adminService.deletePlayer(playerId);

        verify(userRepository, never()).delete(any());
    }
}
