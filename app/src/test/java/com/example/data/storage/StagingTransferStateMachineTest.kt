package com.example.data.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StagingTransferStateMachineTest {

  @Test
  fun `staged item remains locally usable while queued or even if external transfer temporarily fails`() {
    assertTrue(StagingTransferStateMachine.isUsableLocally(TransferStatus.STAGED))
    assertTrue(StagingTransferStateMachine.isUsableLocally(TransferStatus.TRANSFERRING))
    assertTrue(StagingTransferStateMachine.isUsableLocally(TransferStatus.FAILED))
    assertTrue(StagingTransferStateMachine.isUsableLocally(TransferStatus.COMPLETED))
    assertFalse(StagingTransferStateMachine.isUsableLocally(TransferStatus.NONE))
  }

  @Test
  fun `staging file deletion is blocked until target verified and hot cache independent`() {
    assertFalse(
      StagingTransferStateMachine.canDeleteStagingFile(
        transferStatus = TransferStatus.STAGED,
        targetVerified = true,
        hotCacheDependsOnStaging = false,
      ),
    )
    assertFalse(
      StagingTransferStateMachine.canDeleteStagingFile(
        transferStatus = TransferStatus.TRANSFERRING,
        targetVerified = true,
        hotCacheDependsOnStaging = false,
      ),
    )
    assertFalse(
      StagingTransferStateMachine.canDeleteStagingFile(
        transferStatus = TransferStatus.COMPLETED,
        targetVerified = false,
        hotCacheDependsOnStaging = false,
      ),
    )
    assertFalse(
      StagingTransferStateMachine.canDeleteStagingFile(
        transferStatus = TransferStatus.COMPLETED,
        targetVerified = true,
        hotCacheDependsOnStaging = true,
      ),
    )
    assertTrue(
      StagingTransferStateMachine.canDeleteStagingFile(
        transferStatus = TransferStatus.COMPLETED,
        targetVerified = true,
        hotCacheDependsOnStaging = false,
      ),
    )
  }
}
