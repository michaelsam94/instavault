package app.instavault.di

import app.instavault.domain.port.OutboxSync
import app.instavault.outbox.domain.SyncOutbox
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds
    abstract fun outboxSync(impl: SyncOutbox): OutboxSync
}
