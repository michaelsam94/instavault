package app.instavault.database

import app.instavault.domain.port.AccountRepository
import app.instavault.domain.port.BankRepository
import app.instavault.domain.port.BeneficiaryRepository
import app.instavault.domain.port.BillerRepository
import app.instavault.domain.port.DraftRepository
import app.instavault.domain.port.OutboxRepository
import app.instavault.domain.port.TransactionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds @Singleton abstract fun accounts(impl: RoomAccountRepository): AccountRepository
    @Binds @Singleton abstract fun beneficiaries(impl: RoomBeneficiaryRepository): BeneficiaryRepository
    @Binds @Singleton abstract fun billers(impl: RoomBillerRepository): BillerRepository
    @Binds @Singleton abstract fun drafts(impl: RoomDraftRepository): DraftRepository
    @Binds @Singleton abstract fun outbox(impl: RoomOutboxRepository): OutboxRepository
    @Binds @Singleton abstract fun transactions(impl: RoomTransactionRepository): TransactionRepository
    @Binds @Singleton abstract fun banks(impl: RoomBankRepository): BankRepository
}
